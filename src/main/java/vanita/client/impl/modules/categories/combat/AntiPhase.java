package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.world.BlockPlacer;
import vanita.client.impl.util.world.SurroundMath;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Stops enemies pearling into the block next to them (Mio's AntiPhase): a ladder, vine, scaffolding or item frame in
 * the empty block they stand in, so a pearl lands them in it instead of inside the wall.
 */
@AutoService(Module.class)
public class AntiPhase extends Module {
    public enum Material {
        Ladder(Items.LADDER), Vine(Items.VINE), Scaffolding(Items.SCAFFOLDING), ItemFrame(Items.ITEM_FRAME);

        private final Item item;

        Material(Item item) {
            this.item = item;
        }
    }

    /** A ladder against the wall on the given side, in sixteenths: the side of the support block. */
    private record Shape(Direction side, AABB box) {}

    private static final List<Shape> LADDERS = List.of(
            new Shape(Direction.WEST, Block.box(0, 0, 2, 3, 16, 14).bounds()),
            new Shape(Direction.EAST, Block.box(13, 0, 2, 16, 16, 14).bounds()),
            new Shape(Direction.SOUTH, Block.box(2, 0, 0, 14, 16, 3).bounds()),
            new Shape(Direction.NORTH, Block.box(2, 0, 13, 14, 16, 16).bounds()));
    private static final List<Shape> FRAMES = List.of(
            new Shape(Direction.WEST, Block.box(0, 2, 2, 1, 14, 14).bounds()),
            new Shape(Direction.EAST, Block.box(15, 2, 2, 16, 14, 14).bounds()),
            new Shape(Direction.SOUTH, Block.box(2, 2, 0, 14, 14, 1).bounds()),
            new Shape(Direction.NORTH, Block.box(2, 2, 15, 14, 14, 16).bounds()),
            new Shape(Direction.DOWN, Block.box(2, 0, 2, 14, 1, 14).bounds()),
            new Shape(Direction.UP, Block.box(2, 15, 2, 14, 16, 14).bounds()));
    private static final Direction[] SUPPORT_ORDER = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP};

    public final EnumSetting<Material> material = enm("Material", "What to put in their block", Material.Ladder);
    public final BooleanSetting inventory = bool("Inventory", "Also takes the material from the main inventory, swapping with Alt", true);
    public final NumberSetting range = num("Range", "How far the enemy may be", 0.1, 6.0, 4.5, 0.1, null, null).withSuffix("m");
    public final NumberSetting delay = num("Delay", "Time between rounds", 0, 250, 50, 5, null, null).withSuffix("ms");
    public final NumberSetting bpt = num("BPT", "Places per round", 1, 6, 6, 1, null, null);
    public final BooleanSetting strictDirection = bool("StrictDirection", "Only clicks faces that look towards you", false);
    public final BooleanSetting rotate = bool("Rotate", "Looks at what it clicks", false);
    public final BooleanSetting noCrawl = bool("NoCrawl", "Leaves crawling enemies alone", false);
    public final BooleanSetting render = bool("Render", "Shows what was placed", false);
    public final ColorSetting fill = color("Fill", "Fill colour", new Color(189, 153, 255, 8), true).in(render);
    public final ColorSetting outline = color("Outline", "Outline colour", new Color(189, 153, 255, 91), true).in(render);
    public final NumberSetting lineWidth = num("LineWidth", "Outline width", 0.1, 3.0, 1.0, 0.1, null, null).in(render);
    public final BooleanSetting fade = bool("Fade", "Fades the boxes out", true).in(render);
    public final NumberSetting fadeTime = num("FadeTime", "How long the boxes stay", 0.1, 1.0, 1.0, 0.1, null, null).withSuffix("s").in(render);

    private long lastRound;
    private final Map<AABB, Long> placed = new LinkedHashMap<>();

    public AntiPhase() {
        super("AntiPhase", "Stops enemies from pearl-phasing next to you", Category.COMBAT);
    }

    @Override
    public void onDisable() {
        placed.clear();
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || player.isUsingItem()) return;
        long now = System.currentTimeMillis();
        if (now - lastRound < delay.getInt()) return;
        int slot = BlockPlacer.findItem(player, stack -> stack.is(material.get().item), inventory.get());
        // Not ready: the next tick tries again, without waiting for Delay.
        if (slot != BlockPlacer.NONE && !InventorySwap.ready(player, slot)) return;
        lastRound = now;
        if (slot == BlockPlacer.NONE) return;
        List<BlockPlacer.Placement> clicks = new ArrayList<>();
        for (Player other : MC.level.players()) {
            if (clicks.size() >= bpt.getInt()) break;
            if (!valid(player, other)) continue;
            BlockPlacer.Placement placement = resolve(player, other);
            // Two enemies in one block get one click, as when each click went in before the next was planned.
            if (placement != null && clicks.stream().noneMatch(c -> c.pos().equals(placement.pos()))) clicks.add(placement);
        }
        if (clicks.isEmpty()) return;
        // One Alt swap pair for the whole round when the material is in the main inventory; a hotbar slot is clicked
        // with directly, as before.
        HotbarSwap.run(InventorySwap.mode(slot, HotbarSwap.SwapMode.None), slot, () -> {
            int held = InventorySwap.fromInventory(slot) ? player.getInventory().getSelectedSlot() : slot;
            for (BlockPlacer.Placement placement : clicks) {
                if (rotate.get()) {
                    Vec3 eye = player.getEyePosition();
                    float[] aim = RotationMath.rotation(eye.x, eye.y, eye.z, placement.hit().x, placement.hit().y, placement.hit().z);
                    AimArbiter.sendNow(aim[0], aim[1]);
                }
                if (BlockPlacer.place(player, placement, held) && render.get()) placed.put(box(placement), now);
            }
        });
    }

    private boolean valid(LocalPlayer player, Player other) {
        if (other == player || !other.isAlive() || other.isSwimming() || Manager.FRIEND.contains(other.getGameProfile().name())) return false;
        if (SurroundMath.feet(other.getBoundingBox()).size() != 1 || !armored(other)) return false;
        if (noCrawl.get() && other.getBoundingBox().getYsize() <= 1.0) return false;
        if (!MC.level.getEntitiesOfClass(ItemFrame.class, new AABB(feet(other))).isEmpty()) return false;
        return other.distanceTo(player) <= range.getDouble();
    }

    /** Where to click for their block: a ladder or vine against the nearest wall, else any solid neighbour. */
    private BlockPlacer.Placement resolve(LocalPlayer player, Player other) {
        BlockPos feet = feet(other);
        if (!MC.level.getBlockState(feet).isAir()) return null;
        Material mat = material.get();
        if (mat == Material.Ladder || mat == Material.Vine) {
            Shape best = null;
            double bestDist = Double.MAX_VALUE;
            for (Shape shape : LADDERS) {
                BlockPos wall = feet.relative(shape.side());
                if (other.getBoundingBox().intersects(shape.box().move(feet))) continue;
                if (MC.level.getBlockState(wall).canBeReplaced()) continue;
                if (strictDirection.get() && !facesYou(player, wall, shape.side().getOpposite())) continue;
                double dist = other.position().distanceToSqr(Vec3.atCenterOf(wall));
                if (dist < bestDist) {
                    best = shape;
                    bestDist = dist;
                }
            }
            if (best == null) return null;
            return placement(feet, best.side());
        }
        for (Direction dir : SUPPORT_ORDER) {
            BlockPos neighbor = feet.relative(dir);
            if (MC.level.getBlockState(neighbor).canBeReplaced()) continue;
            if (strictDirection.get() && !facesYou(player, neighbor, dir.getOpposite())) continue;
            return placement(feet, dir);
        }
        return null;
    }

    private static BlockPlacer.Placement placement(BlockPos feet, Direction side) {
        BlockPos neighbor = feet.relative(side);
        Direction face = side.getOpposite();
        Vec3 hit = Vec3.atCenterOf(neighbor).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        return new BlockPlacer.Placement(feet, neighbor, face, hit);
    }

    /** The box drawn for a placement. */
    private AABB box(BlockPlacer.Placement placement) {
        Direction side = placement.face().getOpposite();
        List<Shape> shapes = switch (material.get()) {
            case Ladder, Vine -> LADDERS;
            case ItemFrame -> FRAMES;
            case Scaffolding -> List.of();
        };
        for (Shape shape : shapes) {
            if (shape.side() == side) return shape.box().move(placement.pos());
        }
        return new AABB(placement.pos());
    }

    /** StrictDirection: the face of {@code pos} points towards your eyes. */
    private static boolean facesYou(LocalPlayer player, BlockPos pos, Direction face) {
        Vec3 eye = player.getEyePosition();
        Vec3 centre = Vec3.atCenterOf(pos);
        return switch (face.getAxis()) {
            case X -> (eye.x - centre.x) * face.getStepX() > 0.5;
            case Y -> (eye.y - centre.y) * face.getStepY() > 0.5;
            case Z -> (eye.z - centre.z) * face.getStepZ() > 0.5;
        };
    }

    private static BlockPos feet(Player other) {
        return BlockPos.containing(other.getX(), Math.round(other.getY()), other.getZ());
    }

    private static boolean armored(Player other) {
        for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
            if (slot.isArmor() && !other.getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (!render.get() || placed.isEmpty()) return;
        long now = System.currentTimeMillis();
        long life = Math.round(fadeTime.getDouble() * 1000);
        List<AABB> boxes = new ArrayList<>();
        List<Float> shares = new ArrayList<>();
        for (Iterator<Map.Entry<AABB, Long>> it = placed.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<AABB, Long> entry = it.next();
            long age = now - entry.getValue();
            if (age >= life) {
                it.remove();
                continue;
            }
            boxes.add(entry.getKey());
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
