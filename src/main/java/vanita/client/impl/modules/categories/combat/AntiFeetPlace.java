package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.MineEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.world.BlockPlacer;
import vanita.client.impl.util.world.StrictFaces;
import vanita.client.impl.util.world.SurroundMath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Keeps the enemy from putting a broken surround block back, with Speedmine (and AutoMine) breaking it.
 * <p>
 * Mode Glass, with the AutoCrystal (MinePlace):
 * <ol>
 *     <li>Speedmine breaks a block beside the enemy's feet: glass goes in at once, in the same tick, so they cannot put
 *     their block back. The AutoCrystal leaves that hole alone.</li>
 *     <li>Speedmine's Instant breaks the glass again (KeepMining asks Speedmine for it when Instant is off).</li>
 *     <li>The glass breaking is the AutoCrystal's turn: MinePlace puts a crystal in the hole in that tick and hits it.</li>
 *     <li>Once the crystal is gone, glass again, and so on while the enemy stands there.</li>
 * </ol>
 * Mode Rocket: a firework rocket is used in the hole in the same tick, and another whenever it has risen out, while
 * the enemy stands there. No crystal goes in a spot with an entity, and clients that refuse any entity in the way do
 * not place there; vanilla's server itself lets a block through a rocket.
 */
@AutoService(Module.class)
public class AntiFeetPlace extends PlaceModule {
    public static AntiFeetPlace INSTANCE;

    public enum Mode { Glass, Rocket }

    /** After the glass breaks, the AutoCrystal has the ping plus this to place and hit its crystal. */
    static final long CRYSTAL_MARGIN_MS = 150L;
    /** The AutoCrystal's turn never lasts longer than this. */
    static final long CRYSTAL_MAX_MS = 1500L;
    /** Rocket: a click on a spot waits this long for its rocket to show before the next. */
    static final long ROCKET_WAIT_MS = 150L;
    /** A spot with no break for this long is forgotten. */
    private static final long WATCH_MS = 8000L;
    /** Enemies this much further than Range still count: their feet place may be in range. */
    private static final double TARGET_EXTRA = 2.0;

    public final EnumSetting<Mode> mode = enm("Mode", "What goes in the broken surround: glass for the AutoCrystal, or a firework rocket that keeps the spot taken", Mode.Glass);
    public final NumberSetting range = num("Range", "How far from your eyes the glass or rocket may go", 1.0, 6.0, 5.0, 0.5, null, null).withSuffix("m");
    public final BooleanSetting keepMining = bool("KeepMining", "Asks Speedmine to break the glass when its Instant is off", this::glass, true);
    public final BooleanSetting crystalOnBreak = bool("CrystalOnBreak", "Leaves the hole to the AutoCrystal when the glass breaks", this::glass, true);

    /** The feet places being worked on: when the glass may go in (before that, the AutoCrystal's turn). */
    private final Map<BlockPos, Spot> spots = new HashMap<>();
    /** Rocket: when each spot last got a rocket click. */
    private final Map<BlockPos, Long> rocketed = new HashMap<>();

    private static final class Spot {
        long glassFrom;
        long lastBreak;

        Spot(long glassFrom, long now) {
            this.glassFrom = glassFrom;
            this.lastBreak = now;
        }
    }

    public AntiFeetPlace() {
        super("AntiFeetPlace", "Glass or a firework rocket in the enemy's broken surround, so they cannot put it back", Category.COMBAT, false);
        INSTANCE = this;
        hide(attack, autoDisable, jump, chorus, pearl, rubberBand);
        ownSettingsFirst();
        listen(MineEvent.Broken.class, this::onBroken);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        spots.clear();
        rocketed.clear();
    }

    @Override
    public void onDisable() {
        super.onDisable();
        spots.clear();
        rocketed.clear();
    }

    private boolean glass() {
        return mode.get() == Mode.Glass;
    }

    private boolean rocket() {
        return mode.get() == Mode.Rocket;
    }

    // ---- With the AutoCrystal ----

    /**
     * AutoCrystal MinePlace: this break is a block of the enemy's surround (or, Glass, not our glass) and something of
     * ours goes in its place, so no crystal goes there now.
     */
    public static boolean claims(MineEvent.Broken event) {
        AntiFeetPlace module = INSTANCE;
        LocalPlayer player = MC.player;
        if (module == null || !module.isEnabled() || player == null || MC.level == null || event.delayed()) return false;
        if (module.rocket()) return module.feetPlace(player, event.pos()) && module.rocketSlot(player) != BlockPlacer.NONE;
        if (isGlass(event.state())) return !module.crystalOnBreak.get();
        return module.feetPlace(player, event.pos()) && module.blockSlot(player) != BlockPlacer.NONE;
    }

    private void onBroken(MineEvent.Broken event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || event.delayed()) return;
        BlockPos pos = event.pos().immutable();
        if (!feetPlace(player, pos)) return;
        long now = System.currentTimeMillis();
        if (rocket()) {
            spots.put(pos, new Spot(now, now));
            // The surround block just went: the rocket follows in this tick, before the enemy can place theirs again.
            rockets(player);
            return;
        }
        boolean glass = isGlass(event.state());
        long from = glassFrom(glass && crystalOnBreak.get() && AutoCrystal.INSTANCE != null && AutoCrystal.INSTANCE.isEnabled(), now, ping(player));
        spots.put(pos, new Spot(from, now));
        // The surround block just went: the glass follows in this tick, before the enemy can place theirs again.
        if (from <= now) place(player);
    }

    /** When the glass may go in after a break: at once for their block, after the AutoCrystal's turn for our glass. */
    static long glassFrom(boolean crystalTurn, long now, long pingMs) {
        return crystalTurn ? now + Math.min(pingMs + CRYSTAL_MARGIN_MS, CRYSTAL_MAX_MS) : now;
    }

    // ---- Placing ----

    @Override
    protected int blockSlot(LocalPlayer player) {
        return rocket() ? rocketSlot(player) : BlockPlacer.findItem(player, stack -> stack.is(Items.GLASS), useInventory());
    }

    private int rocketSlot(LocalPlayer player) {
        return BlockPlacer.findItem(player, stack -> stack.is(Items.FIREWORK_ROCKET), useInventory());
    }

    @Override
    protected String blockName() {
        return rocket() ? "firework rockets" : "glass";
    }

    @Override
    protected boolean sequential() {
        return true;
    }

    @Override
    protected int supportDepth() {
        return 0;
    }

    @Override
    protected List<BlockPos> positions(LocalPlayer player) {
        long now = System.currentTimeMillis();
        List<BlockPos> out = new ArrayList<>();
        for (Iterator<Map.Entry<BlockPos, Spot>> it = spots.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, Spot> entry = it.next();
            BlockPos pos = entry.getKey();
            Spot spot = entry.getValue();
            if (now - spot.lastBreak > WATCH_MS || !feetPlace(player, pos)) {
                it.remove();
                rocketed.remove(pos);
                continue;
            }
            // Rocket: a rocket is no block for the shared placing; afterPlacing uses them.
            if (rocket() || now < spot.glassFrom || crystalAt(pos)) continue;
            out.add(pos);
        }
        return out;
    }

    /**
     * Rocket: the rockets. Glass and KeepMining: Speedmine without Instant mines the glass again once it stands, when
     * it is not busy with another block.
     */
    @Override
    protected void afterPlacing(LocalPlayer player) {
        if (rocket()) {
            rockets(player);
            return;
        }
        if (!keepMining.get() || !Speedmine.active() || Speedmine.instantRebreak()) return;
        Speedmine.MineView primary = Speedmine.primary();
        for (BlockPos pos : spots.keySet()) {
            if (!isGlass(MC.level.getBlockState(pos))) continue;
            if (primary != null && !primary.pos().equals(pos)) return;
            if (primary == null) Speedmine.mine(pos);
            return;
        }
    }

    // ---- Rockets ----

    /**
     * A rocket in each watched spot that has none, at most BPT: used on the top of the block under the spot, at its
     * centre, so it starts inside the spot. The block must still be gone and the enemy beside it.
     */
    private void rockets(LocalPlayer player) {
        if (player.isPassenger() || player.isSleeping() || MultiTask.shouldPause(this)) return;
        int slot = rocketSlot(player);
        if (slot == BlockPlacer.NONE) return;
        long now = System.currentTimeMillis();
        List<BlockPlacer.Placement> clicks = new ArrayList<>();
        for (BlockPos pos : spots.keySet()) {
            if (clicks.size() >= blocksPerTick.getInt()) break;
            if (!feetPlace(player, pos) || !MC.level.getBlockState(pos).canBeReplaced() || rocketAt(pos)) continue;
            if (!rocketDue(rocketed.get(pos), now)) continue;
            BlockPlacer.Placement click = rocketClick(player, pos);
            if (click != null) clicks.add(click);
        }
        if (clicks.isEmpty()) return;
        boolean swaps = slot >= 0 && slot != player.getInventory().getSelectedSlot();
        if (swaps && (!AutoCrystal.canSwapBesidesEating() || MultiTask.eatBlocksSwap(player))) return;
        if (!InventorySwap.ready(player, slot)) return;
        HotbarSwap.SwapMode swapMode = MultiTask.eatSafe(player, InventorySwap.mode(slot, swap.get()));
        HotbarSwap.run(swapMode, slot, () -> {
            int held = slot == BlockPlacer.OFFHAND ? BlockPlacer.OFFHAND : player.getInventory().getSelectedSlot();
            boolean rotated = false;
            for (BlockPlacer.Placement click : clicks) {
                if (on(rotate)) {
                    float[] face = AutoCrystal.sendable(player, aimAt(player, click.hit()));
                    AimArbiter.sendNow(face[0], face[1]);
                    rotated = true;
                }
                rocketed.put(click.pos(), System.currentTimeMillis());
                BlockPlacer.place(player, click, held);
            }
            if (rotated && AntiCheat.snapBack()) AimArbiter.sendNow(player.getYRot(), player.getXRot());
        });
    }

    /** The rocket click for {@code pos}: the top face of the block under it, within reach. Null for none. */
    private BlockPlacer.Placement rocketClick(LocalPlayer player, BlockPos pos) {
        BlockPos below = pos.below();
        if (MC.level.getBlockState(below).canBeReplaced()) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 hit = rocketHit(below);
        if (eye.distanceTo(hit) > player.blockInteractionRange()) return null;
        boolean mustSee = on(strictDirection) || on(rotate) || AntiCheat.strict() == StrictFaces.Mode.Grim;
        if (mustSee && !facesEye(eye, below, Direction.UP)) return null;
        if (!AntiCheat.faceAllowed(player, below, Direction.UP)) return null;
        return new BlockPlacer.Placement(pos.immutable(), below.immutable(), Direction.UP, hit);
    }

    /** The centre of the top face of {@code below}: a rocket used there starts in the block above. */
    static Vec3 rocketHit(BlockPos below) {
        return new Vec3(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5);
    }

    /** A spot gets another rocket click once the last one has had time to show. */
    static boolean rocketDue(Long clickedAt, long now) {
        return clickedAt == null || now - clickedAt >= ROCKET_WAIT_MS;
    }

    private static boolean rocketAt(BlockPos pos) {
        return !MC.level.getEntitiesOfClass(FireworkRocketEntity.class, new AABB(pos), FireworkRocketEntity::isAlive).isEmpty();
    }

    // ---- Spots ----

    /** {@code pos} is beside the feet of an enemy in reach, and in Range. */
    private boolean feetPlace(LocalPlayer player, BlockPos pos) {
        if (player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) > range.getDouble()) return false;
        double reach = range.getDouble() + TARGET_EXTRA;
        for (Player other : MC.level.players()) {
            if (!enemy(player, other) || player.distanceTo(other) > reach) continue;
            if (beside(other.getBoundingBox(), pos)) return true;
        }
        return false;
    }

    /** {@code pos} is one of the four blocks around the feet of {@code box}. */
    static boolean beside(AABB box, BlockPos pos) {
        return SurroundMath.ring(SurroundMath.feet(box), false).contains(pos);
    }

    private static boolean crystalAt(BlockPos pos) {
        return !MC.level.getEntitiesOfClass(EndCrystal.class, new AABB(pos), EndCrystal::isAlive).isEmpty();
    }

    private static boolean isGlass(BlockState state) {
        return state != null && state.is(Blocks.GLASS);
    }

    private static long ping(LocalPlayer player) {
        PlayerInfo info = MC.getConnection() == null ? null : MC.getConnection().getPlayerInfo(player.getUUID());
        return info == null ? 0 : info.getLatency();
    }
}
