package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.models.Timer;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Nuker: breaks the blocks around you that Mode picks, in Shape, one at a time (or all at once with Creative).
 * With Speedmine on, each block is handed to Speedmine and the next waits until it is done.
 */
@AutoService(Module.class)
public class Nuker extends Module {
    public enum Mode { Shulkers, Bed, WhiteList, BlackList }
    public enum Shape { Sphere, Tunnel, Crosshair }
    public enum Sort { Closest, Furthest, Top, Bottom }

    public final EnumSetting<Mode> mode = enm("Mode", "Which blocks: shulkers, beds, or by the list", Mode.Shulkers);
    public final EnumSetting<Shape> shape = enm("Shape", "Around you, a tunnel ahead, or what you look at", Shape.Sphere);
    public final EnumSetting<Sort> sort = enm("Sort", "Which block goes first", Sort.Closest);
    public final RegistryListSetting whitelist = blocks("Whitelist", "WhiteList: only these; BlackList: all but these");
    public final NumberSetting delay = num("Delay", "Wait between blocks", 0, 500, 50, 1).withSuffix("ms");
    public final NumberSetting range = num("Range", "Reach to the block's centre", 0, 6, 4.5, 0.1).withSuffix("m");
    public final NumberSetting wallRange = num("WallRange", "Reach to blocks you can't see", 0, 6, 4.5, 0.1).withSuffix("m");
    public final BooleanSetting strictDirection = bool("StrictDirection", "Hits a face that is open and turned to you", false);
    public final BooleanSetting rotate = bool("Rotate", "Looks at the face it hits", false);
    public final BooleanSetting creative = bool("Creative", "Every block at once, for creative or instant breaks", false);
    public final BooleanSetting flatten = bool("Flatten", "Leaves the blocks below your feet", false);

    /** Creative's blocks already sent, so a block the server is slow to remove is not sent again. */
    private final Map<BlockPos, Long> sent = new HashMap<>();
    private final Timer last = new Timer();
    private BlockPos mining;

    @Override
    public boolean isFarm() {
        return true;
    }

    public Nuker() {
        super("Nuker", "Breaks blocks around you", Category.PLAYER);
    }

    @Override
    public void onDisable() {
        if (mining != null && MC.gameMode != null) MC.gameMode.stopDestroyBlock();
        mining = null;
        sent.clear();
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) return;
        long now = System.currentTimeMillis();
        sent.values().removeIf(at -> now - at > 1000);
        if (mining != null && !breakable(mining)) mining = null;
        if (!last.passedMs(delay.getLong())) return;
        // Speedmine is still on a block: the next one waits.
        if (Speedmine.primary() != null) return;
        List<BlockPos> targets = targets(player);
        targets.sort(Comparator.comparingDouble(pos -> order(player, pos)));
        for (BlockPos pos : targets) {
            if (flatten.get() && pos.getY() < player.getY()) continue;
            if (!wanted(player, pos)) continue;
            if (!hit(player, pos)) continue;
            last.reset();
            if (!creative.get()) return;
        }
    }

    private List<BlockPos> targets(LocalPlayer player) {
        List<BlockPos> out = new ArrayList<>();
        switch (shape.get()) {
            case Sphere -> {
                double r = range.getDouble();
                int reach = Mth.ceil(r);
                BlockPos origin = player.blockPosition();
                for (int x = -reach; x <= reach; x++) {
                    for (int y = -reach; y <= reach; y++) {
                        for (int z = -reach; z <= reach; z++) {
                            BlockPos cell = origin.offset(x, y, z);
                            if (Math.sqrt(cell.distToCenterSqr(player.position())) <= r) out.add(cell);
                        }
                    }
                }
            }
            case Tunnel -> {
                Direction facing = player.getDirection();
                for (int i = 0; i <= Mth.ceil(range.getDouble()); i++) {
                    for (int h = 0; h < Mth.ceil(player.getBbHeight()); h++) {
                        out.add(player.blockPosition().above(h).relative(facing, i));
                    }
                }
            }
            case Crosshair -> {
                if (MC.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) out.add(hit.getBlockPos());
            }
        }
        return out;
    }

    private double order(LocalPlayer player, BlockPos pos) {
        return switch (sort.get()) {
            case Closest -> player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos));
            case Furthest -> -player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos));
            case Top -> -pos.getY();
            case Bottom -> pos.getY();
        };
    }

    private boolean wanted(LocalPlayer player, BlockPos pos) {
        if (sent.containsKey(pos) || !breakable(pos)) return false;
        double dist = Math.sqrt(pos.distToCenterSqr(player.getEyePosition()));
        if (dist > range.getDouble() || (!visible(player, pos) && dist > wallRange.getDouble())) return false;
        BlockState state = MC.level.getBlockState(pos);
        return switch (mode.get()) {
            case Shulkers -> state.getBlock() instanceof ShulkerBoxBlock;
            case Bed -> state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD;
            case WhiteList -> whitelist.contains(state.getBlock());
            case BlackList -> !whitelist.contains(state.getBlock());
        };
    }

    /** Starts on the block; false when no face of it can be hit. */
    private boolean hit(LocalPlayer player, BlockPos pos) {
        Direction face = Direction.UP;
        if (strictDirection.get()) {
            face = openFace(player, pos);
            if (face == null) return false;
        }
        if (rotate.get()) {
            Vec3 eye = player.getEyePosition();
            Vec3 at = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            float[] rotation = RotationMath.rotation(eye.x, eye.y, eye.z, at.x, at.y, at.z);
            AimArbiter.request(this, AimArbiter.PLAYER, rotation[0], rotation[1]);
        }
        if (Speedmine.active()) return Speedmine.mine(pos);
        if (creative.get()) {
            player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, face));
            player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, face));
            player.connection.send(ServerboundPunchPacket.INSTANCE);
            sent.put(pos.immutable(), System.currentTimeMillis());
            return true;
        }
        selectTool(player, MC.level.getBlockState(pos));
        mining = pos.immutable();
        MC.gameMode.continueDestroyBlock(pos, face);
        Swings.attack(player);
        return true;
    }

    private static void selectTool(LocalPlayer player, BlockState state) {
        Inventory inventory = player.getInventory();
        ItemSaver saver = Manager.MODULE.get(ItemSaver.class);
        boolean careful = saver != null && saver.isEnabled();
        int best = -1;
        float bestSpeed = -1;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            if (careful && !ItemSaver.safe(inventory.getItem(i))) continue;
            float speed = inventory.getItem(i).getDestroySpeed(state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                best = i;
            }
        }
        if (best != -1) inventory.setSelectedSlot(best);
    }

    /** The open face turned most toward your eyes, or null. */
    private static Direction openFace(LocalPlayer player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        Vec3 center = Vec3.atCenterOf(pos);
        Direction best = null;
        double bestDot = 0;
        for (Direction direction : Direction.values()) {
            if (!MC.level.getBlockState(pos.relative(direction)).canBeReplaced()) continue;
            double dot = (eye.x - center.x) * direction.getStepX() + (eye.y - center.y) * direction.getStepY() + (eye.z - center.z) * direction.getStepZ();
            if (dot > bestDot) {
                bestDot = dot;
                best = direction;
            }
        }
        return best;
    }

    private static boolean visible(LocalPlayer player, BlockPos pos) {
        BlockHitResult hit = MC.level.clip(new ClipContext(player.getEyePosition(), Vec3.atCenterOf(pos), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    private static boolean breakable(BlockPos pos) {
        BlockState state = MC.level.getBlockState(pos);
        return !state.isAir() && !state.canBeReplaced() && state.getDestroySpeed(MC.level, pos) >= 0;
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
