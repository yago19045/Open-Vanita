package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.MineEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.grim.GrimRotation;
import vanita.client.impl.grim.GrimTick;
import vanita.client.impl.grim.mine.GrimMineConfig;
import vanita.client.impl.grim.mine.GrimMineCore;
import vanita.client.impl.grim.mine.GrimMinePort;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.combat.Penetrate;
import vanita.client.impl.modules.Profile;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventoryActions;
import vanita.client.impl.util.player.PacketOrder;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.world.MiningMath;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * GrimV3 Speedmine: OpenHachimi's BlockPosBoxMultitask (GrimMineCore) on the real game. The twin of the NORMAL
 * Speedmine, same name and bind; Speedmine's static API delegates here in GrimV3.
 */
@AutoService(Module.class)
public class GrimSpeedmine extends Module implements GrimMinePort {
    public enum SwapAction { Hotbar, Inventory }

    public static GrimSpeedmine INSTANCE;

    /** How long a held tool may stay in the server's hand before HotbarSwap gives it back by itself. */
    private static final long HOLD_MS = 1000L;

    // Grouped by topic, alphabetical inside each group; saved configs still find each setting by its name.
    public final GroupSetting miningGroup = group("Mining");
    public final BooleanSetting checkFly = bool("CheckFly", "Counts elytra flight as off the ground.", true).in(miningGroup);
    public final BooleanSetting checkGround = bool("CheckGround", "Mines 5x slower off the ground, as the server does.", true).in(miningGroup);
    public final BooleanSetting doubleBreak = bool("DoubleBreak", "Leaves each block to the server as a second break.", true).in(miningGroup);
    public final BooleanSetting instantMine = bool("InstantMine", "Breaks a replaced block again at once.", true).in(miningGroup);
    public final BooleanSetting mineAir = bool("MineAir", "Starts on air so a placed block breaks at once.", true).in(miningGroup);
    public final NumberSetting miningTicks = num("MiningTicks", "Ticks the second block holds the tool.", 1, 40, 10, 1).in(miningGroup);
    public final NumberSetting priority = num("Priority", "Priority of a manual click over automatic mines.", 0, 1000, 10, 1).in(miningGroup);
    public final NumberSetting range = num("Range", "Mining reach.", 1.0, 6.0, 5.5, 0.1).in(miningGroup);
    public final NumberSetting retryTicks = num("RetryTicks", "STOPs before a mine that does not break starts over.", 1, 40, 10, 1).in(miningGroup);
    public final NumberSetting speed = num("Speed", "Progress at which the STOP goes out.", 0.5, 1.0, 0.7, 0.01).in(miningGroup);

    public final GroupSetting swapGroup = group("Swap");
    public final BooleanSetting autoSwitch = bool("AutoSwitch", "Holds the best tool while the second block finishes.", true).in(swapGroup);
    public final EnumSetting<SwapAction> swapAction = enm("SwapAction", "Where the tool may come from.", SwapAction.Hotbar).in(swapGroup);

    public final GroupSetting visualsGroup = group("Visuals");
    public final ColorSetting fillEnd = color("FillEnd", "Box fill when done.", new Color(0, 255, 60, 90), true).shade(Shade.LIGHTER).in(visualsGroup);
    public final ColorSetting fillStart = color("FillStart", "Box fill when started.", new Color(255, 30, 30, 90), true).in(visualsGroup);
    public final ColorSetting lineEnd = color("LineEnd", "Box edge when done.", new Color(0, 255, 60, 180), true).shade(Shade.PALE).in(visualsGroup);
    public final ColorSetting lineStart = color("LineStart", "Box edge when started.", new Color(255, 30, 30, 180), true).shade(Shade.LIGHTER).in(visualsGroup);
    public final NumberSetting lineWidth = num("LineWidth", "Width of the box edge.", 0.5, 5.0, 1.5, 0.1).in(visualsGroup);
    public final BooleanSetting render = bool("Render", "Draws the mined blocks.", true).in(visualsGroup);

    private final GrimMineCore core = new GrimMineCore(this, this::config);
    private final Runnable tick = this::onGrimTick;
    private int heldSlot = -1;
    /** The sequence of our last sequenced packet, client thread. */
    private int lastSequence = -1;
    /** The highest sequence the server acknowledged: written on the network thread. */
    private volatile int lastAck = -1;

    public GrimSpeedmine() {
        super("Speedmine", "Hachimi double and instant mine for GrimV3.", Category.PLAYER);
        INSTANCE = this;
        listen(PacketEvent.Send.class, this::onSend);
        listen(PacketEvent.Receive.class, this::onReceive);
    }

    @Override
    public Profile getProfile() {
        return Profile.GRIMV3;
    }

    @Override
    public void onEnable() {
        GrimTick.register(GrimRotation.DEFAULT, tick);
    }

    @Override
    public void onDisable() {
        GrimTick.unregister(tick);
        core.disable();
    }

    private GrimMineConfig config() {
        return new GrimMineConfig(speed.getFloat(), instantMine.get(), doubleBreak.get(), autoSwitch.get(), mineAir.get(),
                checkGround.get(), checkFly.get(), retryTicks.getInt(), miningTicks.getInt());
    }

    private void onGrimTick() {
        if (MC.player == null || MC.level == null || MC.gameMode == null) return;
        core.tick();
    }

    // Any STOP, ours or another module's, restarts the cooldown. Network thread: one long write.
    private void onSend(PacketEvent.Send event) {
        if (event.packet() instanceof ServerboundPlayerActionPacket packet
                && packet.getAction() == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK) core.stopSent();
    }

    // A new world numbers its sequences again from the start: a lower ack replaces the old one.
    private void onReceive(PacketEvent.Receive event) {
        if (event.packet() instanceof ClientboundBlockChangedAckPacket ack) {
            lastAck = ack.sequence();
        } else if (event.packet() instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> packet : bundle.subPackets()) {
                if (packet instanceof ClientboundBlockChangedAckPacket ack) lastAck = ack.sequence();
            }
        }
    }

    public boolean request(BlockPos pos, boolean manual) {
        if (!isEnabled() || MC.player == null || MC.level == null || !inReach(pos)) return false;
        return core.request(pos, manual ? priority.getInt() : 0, manual);
    }

    public GrimMineCore core() { return core; }

    public double range() { return range.getDouble(); }

    public boolean instant() { return instantMine.get(); }

    public boolean doubleBreak() { return doubleBreak.get(); }

    public boolean inReach(BlockPos pos) {
        LocalPlayer player = MC.player;
        return player != null && player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= range.getDouble() * range.getDouble();
    }

    // ---- GrimMinePort ----

    @Override public boolean air(BlockPos pos) { return MC.level.getBlockState(pos).isAir(); }

    @Override public boolean unbreakable(BlockPos pos) { return MC.level.getBlockState(pos).getDestroySpeed(MC.level, pos) < 0f; }

    @Override public boolean selected(BlockPos pos) {
        BlockState state = MC.level.getBlockState(pos);
        return !state.is(Blocks.FIRE) && !state.is(BlockTags.BEDS);
    }

    @Override public Direction face(BlockPos pos) {
        LocalPlayer player = MC.player;
        if (player == null || !inReach(pos)) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 centre = Vec3.atCenterOf(pos);
        Direction best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Direction face : Direction.values()) {
            if (!AntiCheat.faceAllowed(player, pos, face)) continue;
            double distance = eye.distanceToSqr(centre.add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = face;
            }
        }
        return best;
    }

    @Override public int bestTool(BlockPos pos) {
        return MiningMath.bestSlot(MC.player, MC.level.getBlockState(pos), pos, swapAction.get() == SwapAction.Inventory);
    }

    @Override public boolean toolInHand(int slot) {
        if (HotbarSwap.heldBy(this) && heldSlot == slot) return true;
        return slot >= 0 && slot < 9 && slot == ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$carriedIndex();
    }

    @Override public float perTick(BlockPos pos, int slot, boolean grounded) {
        LocalPlayer player = MC.player;
        ItemStack stack = slot < 0 ? ItemStack.EMPTY : player.getInventory().getItem(slot);
        float base = MiningMath.progressPerTick(player, MC.level.getBlockState(pos), pos, stack);
        boolean now = MiningMath.isGrounded(player);
        if (grounded == now) return base;
        return grounded ? base * 5f : base / 5f;
    }

    @Override public boolean onGround() { return MiningMath.isGrounded(MC.player); }

    @Override public boolean held(BlockPos pos) { return Penetrate.holds(pos); }

    @Override public boolean fallFlying() { return MC.player.isFallFlying(); }

    @Override public boolean usingItem() { return MC.player.isUsingItem(); }

    @Override public void start(BlockPos pos, Direction face) {
        send(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, face);
        Swings.attack(MC.player);
    }

    @Override public void fakeStart() {
        send(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, new BlockPos(0, -999, 0), Direction.UP);
    }

    @Override public void stop(BlockPos pos, Direction face) {
        send(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, face);
        Events.post(new MineEvent.Stopped(pos.immutable()));
    }

    @Override public boolean stopWith(int slot, BlockPos pos, Direction face) {
        if (!canSwap(slot)) return false;
        boolean sent = HotbarSwap.run(swapMode(slot), slot, () -> send(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, face));
        // After the swap back, so a listener's own swap does not nest inside it.
        if (sent) Events.post(new MineEvent.Stopped(pos.immutable()));
        return sent;
    }

    @Override public boolean hold(int slot) {
        if (!canSwap(slot)) return false;
        if (!HotbarSwap.runHeld(this, swapMode(slot), slot, HOLD_MS, true, () -> {})) return false;
        heldSlot = slot;
        return true;
    }

    @Override public void release() {
        HotbarSwap.release(this);
        heldSlot = -1;
    }

    @Override public long now() { return System.currentTimeMillis(); }

    @Override public int sequence() { return lastSequence; }

    @Override public boolean answered(int sequence) { return lastAck >= sequence; }

    /**
     * Whether the swap to {@code slot} may go out now: a hotbar slot change waits for a tick with no hit or use before
     * it (Grim PacketOrderE); an inventory click needs the player's own inventory, an empty cursor, a free tick and,
     * under Grim's inventory rules, standing still (Grim MultiActions), as AutoExp and AutoPot do.
     */
    private static boolean canSwap(int slot) {
        if (slot < 9) return PacketOrder.canChangeSlot();
        return PacketOrder.canChangeSlot() && InventoryActions.canClick(MC.player, AntiCheat.grimInventory());
    }

    private static HotbarSwap.SwapMode swapMode(int slot) {
        return slot < 9 ? HotbarSwap.SwapMode.Silent : HotbarSwap.SwapMode.Alt;
    }

    private static void send(ServerboundPlayerActionPacket.Action action, BlockPos pos, Direction face) {
        ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$startPrediction(MC.level,
                sequence -> {
                    INSTANCE.lastSequence = sequence;
                    return new ServerboundPlayerActionPacket(action, pos, face, sequence);
                });
    }

    // ---- Render ----

    @Override
    public void onRender3D(Render3DEvent event) {
        if (!render.get() || MC.level == null) return;
        float delta = event.getDelta();
        BlockPos primary = core.primaryPos();
        if (primary != null && !MC.level.getBlockState(primary).isAir()) {
            box(event, primary, Mth.lerp(delta, core.primaryPrev(), core.primaryProgress()), 1f);
        }
        BlockPos second = core.secondPos();
        if (second != null && !second.equals(primary) && !MC.level.getBlockState(second).isAir()) {
            box(event, second, Mth.lerp(delta, core.secondPrev(), core.secondProgress()), 0.8f);
        }
    }

    private void box(Render3DEvent event, BlockPos pos, float progress, float opacity) {
        float p = Mth.clamp(progress, 0f, 1f);
        AABB full = new AABB(pos);
        AABB box = full.deflate(0.5 * (1.0 - p));
        int fill = blend(fillStart.get(), fillEnd.get(), p, opacity);
        int line = blend(lineStart.get(), lineEnd.get(), p, opacity);
        try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
            fills.box(box, fill);
        }
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            lines.box(box, line, lineWidth.getFloat());
        }
    }

    /** The colour between a and b at progress p, with its alpha scaled by opacity. */
    static int blend(Color a, Color b, float p, float opacity) {
        int alpha = (int) (Mth.lerp(p, a.getAlpha(), b.getAlpha()) * opacity);
        int r = (int) Mth.lerp(p, a.getRed(), b.getRed());
        int g = (int) Mth.lerp(p, a.getGreen(), b.getGreen());
        int bl = (int) Mth.lerp(p, a.getBlue(), b.getBlue());
        return (alpha << 24) | (r << 16) | (g << 8) | bl;
    }
}
