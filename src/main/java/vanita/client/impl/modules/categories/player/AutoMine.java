package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.MineEvent;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.categories.combat.AutoCrystal;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.combat.CrystalDamage;
import vanita.client.impl.util.world.StrictFaces;
import vanita.client.impl.util.world.SurroundMath;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Picks the blocks for Speedmine, as Mio's AutoMine (1.21.11, with the 1.21.1 CombatMine's providers): each tick the
 * providers offer a block at a priority (EnderChests 5, Self 100, Fish 400, Head 599, Feet 600, Burrow 700, Terrain
 * 600/700, Self's escape 1500) and the best goes to Speedmine, which does the mining. Works only while Speedmine is on.
 */
@AutoService(Module.class)
public class AutoMine extends Module {
    public static AutoMine INSTANCE;

    /** A block broken this recently is not picked again (Mio's 200 ms). */
    private static final long RECENT_MS = 200L;
    /** Self Instant: the block just broken is offered again this long. */
    private static final long INSTANT_MS = 150L;
    /** Enemies this far past Speedmine's Range still count. */
    private static final double TARGET_EXTRA = 2.0;
    /** Blast resistance of obsidian: a block this hard holds a crystal off. */
    private static final float RESISTANT = 600f;
    /** A crystal's blast power. */
    private static final float CRYSTAL_POWER = 6f;
    /** A box shrunk this much stands only in the blocks it really covers. */
    private static final double INSET = 0.05;

    private static final Direction[] CRYSTAL_SIDES = {Direction.EAST, Direction.SOUTH, Direction.NORTH, Direction.WEST};

    public final BooleanSetting strictDirection = bool("StrictDirection", "Only blocks with a face AntiCheat's StrictDirection allows", false);
    public final BooleanSetting raytrace = bool("Raytrace", "Only blocks with a face your eyes can see", false);
    public final BooleanSetting ignoreNaked = bool("IgnoreNaked", "Leaves enemies without armour alone", false);
    public final BooleanSetting crystalRange = bool("CrystalRange", "Only mines blocks where AutoCrystal can actually reach the crystal spot", true);

    public final GroupSetting targets = group("Targets");
    public final BooleanSetting bedrock6b6t = bool("Bedrock6b6t", "Mines and treats bedrock as breakable on 6b6t", false).in(targets);
    public final BooleanSetting burrow = bool("Burrow", "Mines the block the enemy stands in", true).in(targets);
    public final BooleanSetting fish = bool("Fish", "Mines the block under an enemy stuck in an unbreakable block", false).in(targets);
    public final BooleanSetting terrain = bool("Terrain", "Mines a block that takes the best crystal spot beside the enemy", false).in(targets);
    public final BooleanSetting enderChests = bool("EnderChests", "Mines ender chests next to you", true).in(targets);
    public final NumberSetting enderRange = num("Range", "How far ender chests are mined", 0.1, 6.0, 2.5, 0.1, null, null).withSuffix("b").in(enderChests);
    public final BooleanSetting head = bool("Head", "Mines the block over the enemy's head", false).in(targets);
    public final BooleanSetting inCrawl = bool("InCrawl", "Head also while the enemy crawls", false).in(head);
    public final BooleanSetting trapOverride = bool("TrapOverride", "Head goes before Feet while AutoTrap is on", false).in(head);
    public final BooleanSetting feet = bool("Feet", "Mines the enemy's surround next to a crystal spot", true).in(targets);
    public final BooleanSetting corners = bool("Corners", "Double: the secondary is the surround block beside the primary", true).in(feet);
    public final BooleanSetting safe = bool("Safe", "Never mines your own surround", true).in(feet);
    public final BooleanSetting self = bool("Self", "Mines yourself out: the block over your head, or under you", true).in(targets);
    public final BooleanSetting face = bool("Face", "Mines the block at your eyes first", false).in(self);
    public final BooleanSetting onlyCrawl = bool("OnlyCrawl", "Self only while you crawl", false).in(self);
    public final BooleanSetting tryCrawl = bool("TryCrawl", "Mines the block you stand in, to crawl out", false).in(self);
    public final BooleanSetting selfInstant = bool("Instant", "Mines the block just broken again for a moment", false).in(self);
    public final BooleanSetting down = bool("Down", "Mines the block under you", true).in(self);
    public final BooleanSetting downPriority = bool("DownPriority", "Down even while your surround holds", false).in(self);

    private final AutoMineCandidates picks = new AutoMineCandidates();
    /** Blocks broken lately, with when. */
    private final Map<BlockPos, Long> recent = new HashMap<>();
    /** Double: the primary waits these ticks after the secondary's start. */
    private BlockPos pending;
    private int pendingTicks;
    private BlockPos lastBroken;
    private long lastBrokenMs;

    public AutoMine() {
        super("AutoMine", "Picks the enemy's blocks for Speedmine to mine, as Mio's AutoMine", Category.PLAYER);
        INSTANCE = this;
        listen(MineEvent.Broken.class, this::onBroken);
    }

    @Override
    public void onEnable() {
        clear();
    }

    @Override
    public void onDisable() {
        clear();
    }

    private void clear() {
        picks.reset();
        recent.clear();
        pending = null;
        lastBroken = null;
    }

    private void onBroken(MineEvent.Broken event) {
        long now = System.currentTimeMillis();
        BlockPos pos = event.pos().immutable();
        recent.put(pos, now);
        lastBroken = pos;
        lastBrokenMs = now;
    }

    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || !Speedmine.active() || MultiTask.shouldPause(this)) return;
        long now = System.currentTimeMillis();
        recent.values().removeIf(at -> now - at > RECENT_MS);

        if (pending != null) {
            if (--pendingTicks > 0) return;
            BlockPos pos = pending;
            pending = null;
            if (canMine(player, pos, now)) Speedmine.mine(pos);
            return;
        }

        picks.reset();
        Player target = target(player);
        if (enderChests.get()) enderChests(player, now);
        if (self.get()) self(player, target, now);
        if (target != null) {
            if (fish.get()) fish(player, target, now);
            if (head.get()) head(player, target, now);
            if (feet.get()) feet(player, target, now);
            if (burrow.get()) burrow(player, target, now);
            if (terrain.get()) terrain(player, target, now);
        }

        if (Speedmine.manual() && picks.priority < AutoMineCandidates.ESCAPE) return;
        BlockPos primary = picks.primary;
        BlockPos secondary = picks.secondary;
        if (picks.cancel && primary != null && !Speedmine.owns(primary)) {
            Speedmine.cancel();
            return;
        }
        if (primary == null) {
            if (secondary == null) return;
            primary = secondary;
            secondary = null;
        }
        boolean doubles = Speedmine.doubles(false);
        if (doubles && Speedmine.busy() && picks.priority < AutoMineCandidates.ESCAPE) return;
        if (Speedmine.owns(primary)) return;
        if (doubles && secondary != null && !secondary.equals(primary) && !Speedmine.owns(secondary) && !Speedmine.busy()) {
            // Speedmine makes its primary the secondary on the next block: the secondary goes first.
            if (Speedmine.mine(secondary)) {
                pending = primary;
                pendingTicks = AutoMineCandidates.doubleDelay(AntiCheat.movementSync());
                return;
            }
        }
        Speedmine.mine(primary);
    }

    // ---- Target ----

    private Player target(LocalPlayer player) {
        double reach = Speedmine.range() + TARGET_EXTRA;
        if (crystalRange.get() && AutoCrystal.INSTANCE != null && AutoCrystal.INSTANCE.isEnabled()) {
            reach = Math.min(reach, AutoCrystal.INSTANCE.placeRange.getDouble() + TARGET_EXTRA);
        }
        Vec3 eye = player.getEyePosition();
        Player best = null;
        float bestCost = Float.MAX_VALUE;
        for (Player other : MC.level.players()) {
            if (other == player || !other.isAlive() || other.isSpectator()) continue;
            if (other.distanceToSqr(player) > reach * reach) continue;
            if (Manager.FRIEND.contains(other.getGameProfile().name())) continue;
            if (ignoreNaked.get() && naked(other)) continue;
            float cost = Math.abs(SurroundMath.yawDifference(player.getYRot(), SurroundMath.yawTo(eye, other.position())));
            if (cost < bestCost) {
                bestCost = cost;
                best = other;
            }
        }
        return best;
    }

    private static boolean naked(Player player) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            if (!player.getItemBySlot(slot).isEmpty()) return false;
        }
        return true;
    }

    // ---- Providers ----

    /** Ender chests next to you, for their obsidian, at the lowest priority. */
    private void enderChests(LocalPlayer player, long now) {
        double reach = enderRange.getDouble();
        Vec3 eye = player.getEyePosition();
        BlockPos center = player.blockPosition();
        int r = (int) Math.ceil(reach) + 1;
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            if (!MC.level.getBlockState(pos).is(Blocks.ENDER_CHEST)) continue;
            double dist = eye.distanceToSqr(Vec3.atCenterOf(pos));
            if (dist > reach * reach || dist >= bestDist || !canMine(player, pos, now)) continue;
            best = pos.immutable();
            bestDist = dist;
        }
        if (best != null) picks.offer(5, best, null, false);
    }

    /** The resistant blocks the enemy stands in, the one being mined first. */
    private void burrow(LocalPlayer player, Player target, long now) {
        AABB box = target.getBoundingBox().deflate(INSET, 0, INSET);
        List<BlockPos> cells = new ArrayList<>();
        int y = (int) Math.round(target.getY());
        for (BlockPos pos : SurroundMath.feet(box)) {
            BlockPos cell = new BlockPos(pos.getX(), y, pos.getZ());
            BlockState state = MC.level.getBlockState(cell);
            if (state.is(Blocks.COBWEB) || state.getBlock() instanceof AnvilBlock) continue;
            if (state.getBlock().getExplosionResistance() < RESISTANT || !canMine(player, cell, now)) continue;
            if (crystalRange.get() && !inCrystalReach(player, cell)) continue;
            cells.add(cell);
        }
        if (cells.isEmpty()) return;
        Vec3 eye = player.getEyePosition();
        cells.sort(Comparator.<BlockPos, Boolean>comparing(pos -> !Speedmine.owns(pos))
                .thenComparingDouble(pos -> eye.distanceToSqr(Vec3.atCenterOf(pos))));
        if (!Speedmine.doubles(false)) picks.offer(700, cells.get(0), null, false);
        else if (cells.size() == 1) picks.offer(500, null, cells.get(0), false);
        else picks.offer(700, cells.get(0), cells.get(1), false);
    }

    /** An enemy stuck in an unbreakable block of one cell: the block under them. */
    private void fish(LocalPlayer player, Player target, long now) {
        Set<BlockPos> cells = SurroundMath.feet(target.getBoundingBox().deflate(INSET, 0, INSET));
        if (cells.size() != 1) return;
        BlockPos cell = cells.iterator().next();
        BlockState state = MC.level.getBlockState(cell);
        if (state.isAir() || mineable(state, cell)) return;
        BlockPos below = cell.below();
        if (!canMine(player, below, now)) return;
        if (Speedmine.doubles(false)) picks.offer(400, null, below, false);
        else picks.offer(400, below, null, false);
    }

    /**
     * The enemy's surround next to a crystal spot, the closest last so it is the primary and the one before it Double's
     * secondary; Corners makes the secondary the block beside it.
     */
    private void feet(LocalPlayer player, Player target, long now) {
        if (!collidesBelow(target)) return;
        Set<BlockPos> feetCells = SurroundMath.feet(target.getBoundingBox().deflate(INSET, 0, INSET));

        Set<BlockPos> protectedCells = safe.get() ? ownProtected(player) : Set.of();
        Set<BlockPos> ownFeet = SurroundMath.feet(player.getBoundingBox().deflate(INSET, 0, INSET));
        Vec3 eye = player.getEyePosition();
        double maxRange = Speedmine.range();
        List<BlockPos> ring = new ArrayList<>();
        for (BlockPos pos : SurroundMath.ring(feetCells, false)) {
            if (protectedCells.contains(pos) || MC.level.getBlockState(pos).is(Blocks.COBWEB)) continue;
            if (ownFeet.size() == 1 && pos.equals(ownFeet.iterator().next().below())) continue;
            ring.add(pos);
        }
        AABB ownBox = player.getBoundingBox();
        ring.sort(Comparator.comparingDouble((BlockPos pos) -> {
            if (new AABB(pos).intersects(ownBox)) return 9999.0;
            double score = eye.distanceToSqr(Vec3.atCenterOf(pos));
            if (!crystalBeside(player, pos)) score += maxRange * maxRange;
            return score;
        }).reversed());

        BlockPos primary = null;
        BlockPos secondary = null;
        boolean rebreak = Speedmine.rebreaks();
        for (BlockPos pos : ring) {
            if (!canMine(player, pos, now)) continue;
            if (!crystalBeside(player, pos) && !rebreak && !ring.contains(pos)) continue;
            if (primary != null && Speedmine.owns(primary)) {
                secondary = pos;
                continue;
            }
            secondary = primary;
            primary = pos;
        }
        if (primary == null) return;
        if (corners.get() && Speedmine.doubles(false)) {
            BlockPos corner = corner(player, primary, now);
            if (corner != null) secondary = corner;
        }
        picks.offer(600, primary, secondary, false);
    }

    /** Corners: a mineable block beside {@code primary}, across its side, over obsidian or bedrock. */
    private BlockPos corner(LocalPlayer player, BlockPos primary, long now) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = primary.relative(side);
            if (!hardBelow(next)) continue;
            if (canMine(player, next, now) && !next.equals(primary)) return next;
        }
        return null;
    }

    /** Your own surround and what stands over it: Safe never mines it. */
    private Set<BlockPos> ownProtected(LocalPlayer player) {
        Set<BlockPos> own = SurroundMath.feet(player.getBoundingBox().deflate(INSET, 0, INSET));
        Set<BlockPos> out = new LinkedHashSet<>(SurroundMath.ring(own, false));
        if (!AntiCheat.movementSync()) {
            if (!lowProfile(player)) {
                for (BlockPos pos : SurroundMath.ring(own, false)) out.add(pos.above());
            }
            out.addAll(SurroundMath.cover(own, player.getBbHeight()));
        }
        if (own.size() <= 2) out.addAll(own);
        return out;
    }

    /** The block over the enemy's head (obsidian with air above), else the blocks over their surround. */
    private void head(LocalPlayer player, Player target, long now) {
        if (!collidesBelow(target)) return;
        boolean crawling = target.isVisuallyCrawling();
        if (crawling && !inCrawl.get()) return;
        AABB inside = target.getBoundingBox().deflate(INSET);
        if (!AntiCheat.twoBTwoT()) {
            for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(inside.minX, inside.minY, inside.minZ),
                    BlockPos.containing(inside.maxX, inside.maxY, inside.maxZ))) {
                BlockState state = MC.level.getBlockState(pos);
                if (!state.isAir() && state.getBlock().getExplosionResistance() >= RESISTANT) return;
            }
        }
        Set<BlockPos> cells = SurroundMath.feet(target.getBoundingBox().deflate(INSET, 0, INSET));
        BlockPos primary = null;
        for (BlockPos pos : SurroundMath.cover(cells, target.getBbHeight())) {
            BlockState state = MC.level.getBlockState(pos);
            if (!state.is(Blocks.OBSIDIAN) || !MC.level.getBlockState(pos.above()).isAir()) continue;
            if (playerIn(pos) || !canMine(player, pos, now)) continue;
            if (crystalRange.get() && !inCrystalReach(player, pos.above())) continue;
            if (primary == null || Speedmine.owns(pos)) primary = pos;
        }
        BlockPos secondary = null;
        for (BlockPos pos : SurroundMath.raised(SurroundMath.ring(cells, false))) {
            if (canMine(player, pos, now)) {
                if (crystalRange.get() && !inCrystalReach(player, pos.above())) continue;
                secondary = pos;
                break;
            }
        }
        if (primary == null) {
            primary = secondary;
            secondary = null;
        }
        if (primary == null) return;
        int priority = Speedmine.owns(primary) || (trapOverride.get() && autoTrapOn()) ? 650 : 599;
        if (crawling && cells.size() == 1 && MC.level.getBlockState(player.blockPosition()).isAir()) {
            picks.offer(650, primary, primary, false);
            return;
        }
        picks.offer(priority, primary, secondary, false);
    }

    /** Mines yourself out: TryCrawl, under you, the block at your eyes, or over your head. */
    private void self(LocalPlayer player, Player target, long now) {
        BlockPos faceBlock = face.get() ? faceBlock(player) : null;
        if ((target == null && faceBlock == null) || player.isFallFlying()) return;
        if (selfInstant.get() && lastBroken != null && now - lastBrokenMs <= INSTANT_MS) {
            picks.offer(100, lastBroken, null, false);
        }
        boolean low = lowProfile(player);
        if (onlyCrawl.get() && !low && faceBlock == null) return;
        int priority = low || faceBlock != null ? AutoMineCandidates.ESCAPE : 100;

        BlockPos own = player.blockPosition();
        if (tryCrawl.get() && !low && canMine(player, own, now)) {
            picks.offer(1000, own, null, false);
            return;
        }
        BlockPos below = own.below();
        if (down.get() && canMine(player, below, now) && (Speedmine.owns(below) || low) && shouldMineDown(player)) {
            picks.offer(priority, below, null, false);
            return;
        }
        if (tryCrawl.get() && low) return;
        BlockPos up = faceBlock != null ? faceBlock
                : BlockPos.containing(player.getX(), player.getY() + player.getBbHeight() - INSET, player.getZ()).above();
        BlockState upState = MC.level.getBlockState(up);
        if (upState.getBlock() instanceof TrapDoorBlock && upState.getValue(BlockStateProperties.HALF) == Half.TOP
                && !upState.getValue(BlockStateProperties.OPEN)) {
            up = up.above();
        }
        if (canMine(player, up, now)) picks.offer(priority, up, null, false);
    }

    /** Down: Mio's check that the fall lands on something and your surround still holds a crystal off. */
    private boolean shouldMineDown(LocalPlayer player) {
        if (!down.get()) return false;
        if (downPriority.get()) return true;
        BlockPos own = player.blockPosition();
        if (MC.level.getBlockState(own.below(2)).canBeReplaced()) return false;
        Set<BlockPos> feetCells = SurroundMath.feet(player.getBoundingBox().deflate(INSET, 0, INSET));
        for (BlockPos pos : SurroundMath.ring(feetCells, false)) {
            BlockState state = MC.level.getBlockState(pos.below());
            if (state.isAir() || state.getBlock().getExplosionResistance() < RESISTANT) return false;
        }
        return true;
    }

    /** Face: the resistant block at your eyes while you stand, when your feet block can go too. */
    private BlockPos faceBlock(LocalPlayer player) {
        if (lowProfile(player)) return null;
        BlockPos eyes = BlockPos.containing(player.getEyePosition());
        BlockState state = MC.level.getBlockState(eyes);
        if (state.getBlock().getExplosionResistance() < RESISTANT || !mineable(state, eyes)) return null;
        BlockState feetState = MC.level.getBlockState(player.blockPosition());
        if (!feetState.isAir() && !mineable(feetState, player.blockPosition())) return null;
        return eyes;
    }

    /**
     * Beside a full surround (all obsidian or bedrock) the block taking the best crystal spot at the enemy's feet goes
     * as Double's secondary; beside a weak surround it is the primary.
     */
    private void terrain(LocalPlayer player, Player target, long now) {
        int feetY = (int) Math.round(target.getY());
        if (picks.primary != null && picks.primary.getY() != feetY) return;
        Set<BlockPos> cells = SurroundMath.feet(target.getBoundingBox().deflate(INSET, 0, INSET));
        boolean weak = false;
        for (BlockPos pos : SurroundMath.ring(cells, false)) {
            if (!hard(MC.level.getBlockState(pos))) weak = true;
        }
        BlockState ownState = MC.level.getBlockState(target.blockPosition());
        if (!weak && ownState.getBlock().getExplosionResistance() >= RESISTANT) return;

        BlockPos center = target.blockPosition();
        BlockPos best = null;
        float bestDamage = 0f;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos base = new BlockPos(center.getX() + dx, feetY - 1, center.getZ() + dz);
                if (!hard(MC.level.getBlockState(base))) continue;
                BlockPos spot = base.above();
                if (crystalRange.get() && !inCrystalReach(player, spot)) continue;
                BlockState state = MC.level.getBlockState(spot);
                float damage = CrystalDamage.explosion(target, new Vec3(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5), CRYSTAL_POWER, MC.level);
                if (state.isAir()) {
                    if (damage >= CRYSTAL_POWER) return;
                    continue;
                }
                if (hard(state) || (damage <= 4f && !Speedmine.owns(spot))) continue;
                if (damage > bestDamage && canMine(player, spot, now)) {
                    bestDamage = damage;
                    best = spot;
                }
            }
        }
        if (best == null) return;
        if (weak) picks.offer(700, best, picks.secondary, false);
        else if (picks.priority <= 600) picks.secondary(best);
    }

    // ---- Checks ----

    /** Speedmine can mine it from here: in range, not broken just now, a face allowed and seen when asked. */
    private boolean canMine(LocalPlayer player, BlockPos pos, long now) {
        Long at = recent.get(pos);
        if (at != null && now - at <= RECENT_MS && !Speedmine.owns(pos)) return false;
        BlockState state = MC.level.getBlockState(pos);
        if (!mineable(state, pos) || !Speedmine.inRange(pos)) return false;
        if (!strictDirection.get() && !raytrace.get()) return true;
        Vec3 eye = player.getEyePosition();
        for (Direction side : Direction.values()) {
            if (strictDirection.get() && !AntiCheat.faceAllowed(player, pos, side)) continue;
            if (raytrace.get() && !StrictFaces.visible(eye, pos, side)) continue;
            return true;
        }
        return false;
    }

    private boolean mineable(BlockState state, BlockPos pos) {
        if (state.canBeReplaced()) return false;
        if (bedrock6b6t.get() && state.is(Blocks.BEDROCK)) return true;
        return state.getDestroySpeed(MC.level, pos) >= 0f;
    }

    private static boolean hard(BlockState state) {
        return state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN) || state.is(Blocks.BEDROCK);
    }

    private static boolean hardBelow(BlockPos pos) {
        return hard(MC.level.getBlockState(pos.below()));
    }

    boolean inCrystalReach(LocalPlayer player, BlockPos spot) {
        if (!crystalRange.get()) return true;
        AutoCrystal ac = AutoCrystal.INSTANCE;
        if (ac == null || !ac.isEnabled()) return true;
        Vec3 eye = player.getEyePosition();
        Vec3 spotCenter = Vec3.atCenterOf(spot);
        double distSq = eye.distanceToSqr(spotCenter);
        boolean visible = Speedmine.canSee(player, spot);
        double maxDist = visible ? ac.placeRange.getDouble() : ac.placeWallRange.getDouble();
        return distSq <= maxDist * maxDist;
    }

    /** A crystal fits next to {@code pos} once it is gone: an empty spot over obsidian or bedrock. */
    private boolean crystalBeside(LocalPlayer player, BlockPos pos) {
        for (Direction side : CRYSTAL_SIDES) {
            BlockPos spot = pos.relative(side);
            if (!hardBelow(spot)) continue;
            if (MC.level.getBlockState(spot).isAir() && MC.level.getBlockState(spot.above()).isAir()) {
                if (inCrystalReach(player, spot)) return true;
            }
        }
        return false;
    }

    private static boolean collidesBelow(Player target) {
        return !MC.level.noCollision(target, target.getBoundingBox().move(0, -0.1, 0));
    }

    private static boolean lowProfile(Player player) {
        return player.isVisuallyCrawling() || player.getBbHeight() < 1.0f;
    }

    private static boolean playerIn(BlockPos pos) {
        AABB box = new AABB(pos);
        for (Player other : MC.level.players()) {
            if (other.getBoundingBox().intersects(box)) return true;
        }
        return false;
    }

    private static boolean autoTrapOn() {
        for (Module module : Manager.MODULE.getModules()) {
            if (module.getName().equals("AutoTrap")) return module.isEnabled();
        }
        return false;
    }
}
