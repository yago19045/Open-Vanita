package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.combat.EntityIds;
import vanita.client.impl.util.models.Timer;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.MoveUtil;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.world.BlockPlacer;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Scaffold: places a block under you as you walk, Offset blocks ahead while on the ground. Tower lifts you a
 * block when you hold jump alone; Telly keeps the line at the height you started from while you jump.
 */
@AutoService(Module.class)
public class Scaffold extends Module {
    public enum Selection { Any, WhiteList, BlackList }
    public enum Swap { None, Normal, Silent }

    private static Scaffold instance;

    public final EnumSetting<Selection> selection = enm("Selection", "Which blocks it may use", Selection.Any);
    public final RegistryListSetting blocks = blocks("Blocks", "The list Selection reads");
    public final EnumSetting<Swap> swap = enm("Swap", "None uses the held block; Silent swaps back after", Swap.None);
    public final BooleanSetting inventory = bool("Inventory", "Also takes blocks from the main inventory, swapping with Alt", true);
    public final NumberSetting delay = num("Delay", "Wait between blocks", 0, 300, 180, 1).withSuffix("ms");
    public final NumberSetting offset = num("Offset", "Blocks ahead while walking", 0, 3, 0, 1);
    public final BooleanSetting tower = bool("Tower", "Holding only jump builds straight up", true);
    public final BooleanSetting safeWalk = bool("SafeWalk", "Stops you at edges", true);
    public final BooleanSetting airPlace = bool("AirPlace", "Places with nothing next to it", false);
    public final BooleanSetting strictDirection = bool("StrictDirection", "Only faces turned to you", true);
    public final BooleanSetting telly = bool("Telly", "Keeps the height you started at while jumping", false);
    public final BooleanSetting rotate = bool("Rotate", "Looks at the face it places on", true);
    public final BooleanSetting stopSprinting = bool("StopSprinting", "No sprint while placing", false);
    public final BooleanSetting attack = bool("Attack", "Hits crystals in the way", true);
    public final BooleanSetting render = bool("Render", "Shows the blocks as they are placed", true);
    public final NumberSetting lineWidth = num("LineWidth", "Outline width", 0.5, 5, 1, 0.1).in(render);
    public final ColorSetting fill = color("Fill", "Fill colour", new Color(0x08bd99ff, true), true).in(render);
    public final ColorSetting outline = color("Outline", "Outline colour", new Color(0xffbd99ff, true), true).in(render);
    public final BooleanSetting fade = bool("Fade", "The boxes fade out", true).in(render);
    public final NumberSetting fadeTime = num("FadeTime", "How long a box stays", 0.1, 1, 1, 0.05).withSuffix("s").in(render);

    private final Timer placedAt = new Timer();
    private final Timer aimedAt = new Timer();
    private final Timer attackedAt = new Timer();
    private final Map<BlockPos, Long> placed = new HashMap<>();
    private float[] aim;
    private double startY;
    private int lastFloor;

    public Scaffold() {
        super("Scaffold", "Places blocks under you as you walk", Category.PLAYER);
        instance = this;
    }

    /** MixinPlayer: SafeWalk stops at edges as if sneaking. */
    public static boolean clipsAtEdges() {
        return instance != null && instance.isEnabled() && instance.safeWalk.get() && MC.player != null && !MC.player.isPassenger();
    }

    @Override
    public void onEnable() {
        aim = null;
        lastFloor = Integer.MIN_VALUE;
        placed.clear();
        if (MC.player != null) startY = MC.player.getY();
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || player.isPassenger()) return;
        if (!MoveUtil.moving(player) || player.horizontalCollision) startY = player.getY();
        int slot = blockSlot(player);
        if (slot == -1 || (swap.get() == Swap.None && slot != player.getInventory().getSelectedSlot())) return;
        Block block = ((BlockItem) player.getInventory().getItem(slot).getItem()).getBlock();
        BlockPlacer.Placement placement = find(player, block);
        if (placement != null && attack.get()) clearCrystals(player, placement.pos());
        if (placement != null && rotate.get()) aim = rotation(player, placement);
        if (aim != null) AimArbiter.request(this, AimArbiter.SCAFFOLD, aim[0], aim[1]);
        if (aimedAt.passedMs(500)) aim = null;
        tower(player, placement);
        if (placement == null || !placedAt.passedMs(delay.getLong()) || !free(placement.pos(), block)) return;
        if (!InventorySwap.ready(player, slot)) return;
        if (stopSprinting.get()) player.setSprinting(false);
        // A main inventory block can only be Alt-swapped in for the click, so Normal keeps it there too.
        if (swap.get() == Swap.Normal && !InventorySwap.fromInventory(slot)) player.getInventory().setSelectedSlot(slot);
        if (InventorySwap.place(player, placement, slot)) {
            placed.put(placement.pos(), System.currentTimeMillis());
            placedAt.reset();
            aimedAt.reset();
        }
    }

    /**
     * The slot of the best block: the held one if it will do, else a full block before a partial one in the hotbar,
     * then, with Inventory, in the main inventory.
     */
    private int blockSlot(LocalPlayer player) {
        Inventory inventory = player.getInventory();
        int held = inventory.getSelectedSlot();
        if (score(player, inventory.getItem(held)) > 0) return held;
        int best = bestBlock(player, 0, Inventory.getSelectionSize());
        if (best != -1 || !this.inventory.get()) return best;
        return bestBlock(player, Inventory.getSelectionSize(), Inventory.INVENTORY_SIZE);
    }

    /** The slot in {@code from} until {@code to} with the best block, a full one before a partial one; -1 for none. */
    private int bestBlock(LocalPlayer player, int from, int to) {
        Inventory inventory = player.getInventory();
        int best = -1;
        int bestScore = 0;
        for (int i = from; i < to; i++) {
            int score = score(player, inventory.getItem(i));
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    private int score(LocalPlayer player, ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return 0;
        Block block = item.getBlock();
        boolean listed = blocks.contains(block);
        if ((selection.get() == Selection.WhiteList && !listed) || (selection.get() == Selection.BlackList && listed)) return 0;
        VoxelShape shape = block.defaultBlockState().getCollisionShape(MC.level, BlockPos.ZERO);
        if (shape.isEmpty()) return 0;
        // Sand and gravel only when there is ground right under them.
        if (block instanceof FallingBlock && !player.onGround()) return 0;
        return block.defaultBlockState().isCollisionShapeFullBlock(MC.level, BlockPos.ZERO) ? 2 : 1;
    }

    private BlockPlacer.Placement find(LocalPlayer player, Block block) {
        AABB box = player.getBoundingBox();
        Vec3 base = new Vec3((box.minX + box.maxX) / 2, telly.get() ? startY : box.minY, (box.minZ + box.maxZ) / 2);
        double floor = floorBelow(player, base.y);
        boolean ground = player.onGround();
        Direction ahead = Direction.fromYRot(movementYaw(player));
        BlockPos pos = null;
        for (int i = 0; i <= offset.getInt() && (i == 0 || (MoveUtil.moving(player) && ground)); i++) {
            BlockPos cell = BlockPos.containing(base.x, floor, base.z).relative(ahead, i);
            if (!ground && !telly.get() && !MC.level.getBlockState(cell).canBeReplaced()) cell = cell.above();
            if (free(cell, block)) {
                pos = cell;
                break;
            }
        }
        if (pos == null) return null;
        Direction side = support(player, pos);
        if (side != null) return placement(player, pos, side);
        for (Direction direction : Direction.values()) {
            if (direction == Direction.UP) continue;
            BlockPos next = pos.relative(direction);
            if (!free(next, block)) continue;
            Direction nextSide = support(player, next);
            if (nextSide != null) return placement(player, next, nextSide);
        }
        if (!airPlace.get()) return null;
        return new BlockPlacer.Placement(pos, pos, Direction.DOWN, Vec3.atCenterOf(pos));
    }

    /** The top of the ground under the box's middle (and corners on the ground), less a hair; a block down if none. */
    private double floorBelow(LocalPlayer player, double y) {
        AABB box = player.getBoundingBox();
        List<Vec3> samples = new ArrayList<>();
        samples.add(new Vec3((box.minX + box.maxX) / 2, y, (box.minZ + box.maxZ) / 2));
        if (player.onGround()) {
            samples.add(new Vec3(box.minX, y, box.minZ));
            samples.add(new Vec3(box.maxX, y, box.minZ));
            samples.add(new Vec3(box.minX, y, box.maxZ));
            samples.add(new Vec3(box.maxX, y, box.maxZ));
        }
        double best = -999.0;
        for (Vec3 sample : samples) {
            BlockHitResult hit = MC.level.clip(new ClipContext(sample, sample.add(0, -1, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            double top = hit.getType() == HitResult.Type.MISS ? sample.y - 1 : hit.getLocation().y - 0.01;
            best = Math.max(best, top);
        }
        return best;
    }

    /** The side of {@code pos} with a solid block to click, or null. StrictDirection wants the clicked face toward you. */
    private Direction support(LocalPlayer player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        for (Direction direction : Direction.values()) {
            BlockPos neighbor = pos.relative(direction);
            if (!MC.level.isInWorldBounds(neighbor) || MC.level.getBlockState(neighbor).getCollisionShape(MC.level, neighbor).isEmpty()) continue;
            if (strictDirection.get()) {
                Direction face = direction.getOpposite();
                Vec3 faceCenter = Vec3.atCenterOf(neighbor).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
                double toward = (eye.x - faceCenter.x) * face.getStepX() + (eye.y - faceCenter.y) * face.getStepY() + (eye.z - faceCenter.z) * face.getStepZ();
                if (toward < 0) continue;
            }
            return direction;
        }
        return null;
    }

    /** Clicks the neighbour near your feet: its top for a block below, or just under its top for one beside. */
    private BlockPlacer.Placement placement(LocalPlayer player, BlockPos pos, Direction side) {
        BlockPos neighbor = pos.relative(side);
        Direction face = side.getOpposite();
        VoxelShape shape = MC.level.getBlockState(neighbor).getCollisionShape(MC.level, neighbor);
        double x = Mth.clamp(player.getX(), neighbor.getX(), neighbor.getX() + 1);
        double z = Mth.clamp(player.getZ(), neighbor.getZ(), neighbor.getZ() + 1);
        double y = side == Direction.DOWN ? pos.getY() : neighbor.getY() + (shape.isEmpty() ? 0.5 : shape.bounds().maxY - 0.01);
        return new BlockPlacer.Placement(pos, neighbor, face, new Vec3(x, y, z));
    }

    /** Looks at the click; walking near that way, it looks back along your path instead, as Mio does. */
    private float[] rotation(LocalPlayer player, BlockPlacer.Placement placement) {
        Vec3 eye = player.getEyePosition();
        Vec3 at = placement.hit();
        float[] rotation = RotationMath.rotation(eye.x, eye.y, eye.z, at.x, at.y, at.z);
        if (MoveUtil.moving(player)) {
            float back = movementYaw(player) + 180f;
            if (Mth.degreesDifferenceAbs(back, rotation[0]) < 60f) rotation[0] = back;
        }
        aimedAt.reset();
        return rotation;
    }

    private static float movementYaw(LocalPlayer player) {
        double[] motion = MoveUtil.strafe(player, 1.0);
        if (motion[0] == 0 && motion[1] == 0) return player.getYRot();
        return (float) (Math.toDegrees(Math.atan2(motion[1], motion[0])) - 90.0);
    }

    /** Holding jump alone: each new block height starts a 0.42 jump straight up. */
    private void tower(LocalPlayer player, BlockPlacer.Placement placement) {
        int floor = Mth.floor(player.getY());
        if (floor == lastFloor) return;
        lastFloor = floor;
        Input keys = player.input.keyPresses;
        if (!tower.get() || !keys.jump() || keys.forward() != keys.backward() || keys.left() != keys.right() || placement == null) return;
        player.setDeltaMovement(0, 0.42, 0);
    }

    /** Nothing but items, orbs and arrows (and crystals, with Attack) stands in the spot. */
    private boolean free(BlockPos pos, Block block) {
        if (!MC.level.getBlockState(pos).canBeReplaced() || !MC.level.getWorldBorder().isWithinBounds(pos) || !MC.level.isInWorldBounds(pos)) return false;
        VoxelShape shape = block.defaultBlockState().getCollisionShape(MC.level, pos);
        if (shape.isEmpty()) return true;
        AABB box = shape.bounds().move(pos);
        for (Entity entity : MC.level.getEntities((Entity) null, box, Entity::isAlive)) {
            if (!entity.blocksBuilding) continue;
            if (entity instanceof EndCrystal && attack.get()) continue;
            return false;
        }
        return true;
    }

    private void clearCrystals(LocalPlayer player, BlockPos pos) {
        if (!attackedAt.passedMs(100)) return;
        for (EndCrystal crystal : MC.level.getEntitiesOfClass(EndCrystal.class, new AABB(pos), Entity::isAlive)) {
            if (!player.isWithinAttackRange(player.getActiveItem(), crystal.getBoundingBox(), 0.0)) continue;
            ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$syncSlot();
            MC.getConnection().send(EntityIds.attackPacket(crystal.getId()));
            Swings.attack(player);
            player.resetAttackStrengthTicker();
            attackedAt.reset();
            return;
        }
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (!render.get() || placed.isEmpty()) return;
        long now = System.currentTimeMillis();
        long life = Math.round(fadeTime.getDouble() * 1000);
        List<AABB> boxes = new ArrayList<>();
        List<Float> shares = new ArrayList<>();
        for (Iterator<Map.Entry<BlockPos, Long>> it = placed.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, Long> entry = it.next();
            long age = now - entry.getValue();
            if (age >= life) {
                it.remove();
                continue;
            }
            boxes.add(new AABB(entry.getKey()));
            shares.add(fade.get() ? 1f - (float) age / life : 1f);
        }
        if (boxes.isEmpty()) return;
        try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
            for (int i = 0; i < boxes.size(); i++) fills.box(boxes.get(i), argb(fill.get(), shares.get(i)));
        }
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            for (int i = 0; i < boxes.size(); i++) lines.box(boxes.get(i), argb(outline.get(), shares.get(i)), lineWidth.getFloat());
        }
    }

    private static int argb(Color color, float share) {
        int alpha = Math.round(color.getAlpha() * share);
        return (alpha << 24) | (color.getRGB() & 0x00FFFFFF);
    }
}
