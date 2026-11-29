package vanita.client.impl.modules.categories.combat;

import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.util.combat.CrystalRules;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.MaceUtil;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.world.OffhandPlacer;
import vanita.client.impl.util.world.OffhandRefusal;
import vanita.client.mixin.LivingEntityEffectParticlesAccessor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The AutoCrystal with AntiCheat MovementSync on. At tick HEAD it hits the best crystal behind one silent rotation, then
 * places on the best base with no aim at all, 6 blocks of place reach and 3 of break reach measured from the eye height
 * that reaches furthest. A crystal is also hit the moment its spawn packet lands, on the rotation the server already has,
 * and a block turning to air re-runs hit and place at once.
 */
final class GrimCrystal {
    private static final double PLACE_RANGE_SQ = 36.0;
    private static final double BREAK_RANGE_SQ = 9.0;
    private static final double MAX_DAMAGE_DIST_SQ = 144.0;
    /** Health a blast must leave you, on top of its damage. */
    private static final float SELF_MARGIN = 1.5f;
    /** How far an enemy's eye may be from a crystal to explode it (SelfDefense). */
    private static final double ENEMY_HIT_RANGE = 6.0;
    private static final long TRACK_MS = 1750L;
    private static final long PENDING_MS = 40L;
    private static final double ANTI_CHINESE_RADIUS_SQ = 9.0;
    private static final int BREAK_PRIORITY = 60;
    private static final int[][] FACE_OFFSETS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static int resistanceRgb = Integer.MIN_VALUE;

    private record TargetCache(Vec3 pos, AABB box, float hp, float abs, float armorPercent, boolean facePlacing, float armor, float toughness,
                               float resistMult, int protPoints, boolean resistant) {}

    private record PlaceCandidate(BlockPos base, BlockPos airPos, Vec3 center, float bound) {}

    private record PlaceTarget(BlockPos base, float damage) {}

    private final AutoCrystal module;
    /** Our places by crystal (air) position; read from the network thread too (onCrystalSpawn). */
    private final Map<Long, Long> crystalPlaces = new ConcurrentHashMap<>();
    /** Our places not yet seen to land; a spot here waits before another place. Cleared when its crystal is hit on spawn. */
    private final Map<Long, Long> pendingPlaces = new ConcurrentHashMap<>();
    private final Set<Integer> deadIds = ConcurrentHashMap.newKeySet();
    private final Map<Integer, Long> resistanceSeen = new ConcurrentHashMap<>();
    private final Set<BlockPos> seeThrough = new HashSet<>();
    private final List<PlaceCandidate> candidates = new ArrayList<>();
    private long placeTimerMs;
    /** DamageSync: the last place of a spot under GrimMinDamage. */
    private long syncedPlaceMs;
    /** BasePlace: Delay counts from this (a base placed or a crystal hit); the last base placed waits for its crystal. */
    private long baseTimerMs;
    private BlockPos lastForcedBase;
    private long breakTimerMs;
    private float lastBestDamage;
    private boolean pendingPlacement;
    private BlockPos activePlaceBase;
    private boolean committedPlaceInFlight;
    private int lastReactorPlaceTick = -1;
    private volatile float serverYaw;
    private volatile float serverPitch;

    GrimCrystal(AutoCrystal module) {
        this.module = module;
    }

    void reset() {
        crystalPlaces.clear();
        pendingPlaces.clear();
        deadIds.clear();
        resistanceSeen.clear();
        placeTimerMs = System.currentTimeMillis();
        baseTimerMs = 0L;
        lastForcedBase = null;
        breakTimerMs = placeTimerMs;
        lastBestDamage = 0f;
        pendingPlacement = false;
        activePlaceBase = null;
        committedPlaceInFlight = false;
        lastReactorPlaceTick = -1;
    }

    boolean hasPendingPlacement() {
        return pendingPlacement;
    }

    float lastBestDamage() {
        return lastBestDamage;
    }

    void onSent(Packet<?> packet) {
        if (packet instanceof ServerboundMovePlayerPacket move && move.hasRotation()) {
            serverYaw = move.getYRot(0f);
            serverPitch = move.getXRot(0f);
        }
    }

    void onReceive(Packet<?> packet) {
        if (MC.level == null) return;
        // Entity spawns come in a bundle: each part is handled as if it came alone.
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> sub : bundle.subPackets()) receive(sub);
            return;
        }
        receive(packet);
    }

    private void receive(Packet<?> packet) {
        if (packet instanceof ClientboundEntityEventPacket event) {
            if (event.getEventId() == 3) {
                Entity entity = event.getEntity(MC.level);
                if (entity != null) deadIds.add(entity.getId());
            }
        } else if (packet instanceof ClientboundAddEntityPacket add) {
            onCrystalSpawn(add);
        } else if (packet instanceof ClientboundBlockUpdatePacket update) {
            handleBlockUpdate(update);
        } else if (packet instanceof ClientboundContainerSetContentPacket content && content.containerId() == 0) {
            // The server answers a refused offhand crystal with the whole inventory: use the hotbar for a while.
            OffhandRefusal.resync(System.currentTimeMillis());
        }
    }

    private void handleBlockUpdate(ClientboundBlockUpdatePacket update) {
        BlockPos pos = update.getPos().immutable();
        boolean nowAir = update.getBlockState().isAir();
        MC.execute(() -> {
            if (module.isEnabled() && nowAir) onBlockGone(pos);
        });
    }

    private static boolean busy(LocalPlayer player) {
        if (!player.isUsingItem()) return false;
        return player.getUsedItemHand() == InteractionHand.MAIN_HAND || player.getUseItem().has(DataComponents.CONSUMABLE);
    }

    private static boolean ready(LocalPlayer player) {
        return player != null && MC.level != null && MC.gameMode != null && MC.getConnection() != null && !player.isDeadOrDying();
    }

    private boolean breakReady() {
        return module.breakCrystals.get() && System.currentTimeMillis() - breakTimerMs >= module.breakDelay.getInt();
    }

    private void onCrystalSpawn(ClientboundAddEntityPacket add) {
        LocalPlayer player = MC.player;
        if (!module.breakCrystals.get() || module.breakDelay.getInt() != 0 || add.getType() != EntityTypes.END_CRYSTAL || !ready(player)) return;
        if (busy(player) || AutoMace.engaged()) return;
        EndCrystal crystal = new EndCrystal(EntityTypes.END_CRYSTAL, MC.level);
        crystal.setPos(add.getX(), add.getY(), add.getZ());
        crystal.setId(add.getId());
        AABB box = crystal.getBoundingBox();
        if (distSqToBox(bestReachEye(player, box), box) > BREAK_RANGE_SQ) return;
        float optimistic = maxDamageSelf(player, crystal.position());
        float health = player.getHealth() + player.getAbsorptionAmount();
        boolean defend = defends(module.grimSelfDefense.get(), ours(crystal.position()), enemyCanHit(player, crystal.position()), optimistic, health);
        if (!defend && (optimistic > module.grimMaxSelf.getFloat() || optimistic + SELF_MARGIN >= health)) return;
        if (!canBreak(player, crystal, serverYaw, serverPitch)) {
            aimAndHit(player, crystal);
            return;
        }
        MC.getConnection().send(vanita.client.impl.util.combat.EntityIds.attackPacket(crystal.getId()));
        MC.getConnection().send(ServerboundPunchPacket.INSTANCE);
        // The hit goes out before any later click, so the spot is free for the next place: no pending wait for it.
        pendingPlaces.remove(BlockPos.containing(crystal.position()).asLong());
        if (module.sequential.get()) MC.execute(this::sequentialPlace);
    }

    /**
     * The spawned crystal is off the last aim sent: on the main thread, as soon as it runs (not the next tick), the aim
     * goes out as the break's silent rotation, then the hit, then Sequential's place.
     */
    private void aimAndHit(LocalPlayer player, EndCrystal crystal) {
        Vec3 eye = player.getEyePosition(1f);
        Vec3 hit = closestPoint(eye, crystal.getBoundingBox());
        float[] angles = RotationMath.rotation(eye.x, eye.y, eye.z, hit.x, hit.y, hit.z);
        if (!canBreak(player, crystal, angles[0], angles[1])) return;
        int id = crystal.getId();
        long spot = BlockPos.containing(crystal.position()).asLong();
        MC.execute(() -> {
            if (!module.isEnabled() || !ready(MC.player) || busy(MC.player) || deadIds.contains(id)) return;
            AimArbiter.silent(BREAK_PRIORITY, angles[0], angles[1]);
            MC.getConnection().send(vanita.client.impl.util.combat.EntityIds.attackPacket(id));
            MC.getConnection().send(ServerboundPunchPacket.INSTANCE);
            pendingPlaces.remove(spot);
            if (module.sequential.get()) sequentialPlace();
        });
    }

    /**
     * Sequential: right after Instant hits a crystal, the next place goes out without waiting for the tick; one a
     * tick, shared with the block-gone place.
     */
    private void sequentialPlace() {
        LocalPlayer player = MC.player;
        if (!module.isEnabled() || !module.place.get() || !ready(player) || busy(player) || AutoMace.engaged()) return;
        if (player.tickCount == lastReactorPlaceTick) return;
        updateSeeThrough();
        List<TargetCache> targets = collectTargets(player, 18.0);
        if (System.currentTimeMillis() - placeTimerMs < placeDelayFor(targets)) return;
        lastReactorPlaceTick = player.tickCount;
        committedPlaceInFlight = false;
        PlaceTarget place = paced(findBestPlace(player, targets), targets);
        if (place != null && doPlace(player, place, false)) {
            placeTimerMs = System.currentTimeMillis();
            notePlaced(place);
        }
    }

    private void onBlockGone(BlockPos pos) {
        LocalPlayer player = MC.player;
        if (!ready(player) || busy(player) || AutoMace.engaged()) return;
        if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > 64.0) return;
        updateSeeThrough();
        List<TargetCache> targets = collectTargets(player, 18.0);
        if (breakReady()) {
            EndCrystal target = findBestCrystal(player, targets);
            if (target == null) target = findDefenseCrystal(player);
            if (target != null) {
                breakCrystal(player, target);
                breakTimerMs = System.currentTimeMillis();
                return;
            }
        }
        if (module.place.get() && System.currentTimeMillis() - placeTimerMs >= placeDelayFor(targets) && player.tickCount != lastReactorPlaceTick) {
            lastReactorPlaceTick = player.tickCount;
            committedPlaceInFlight = false;
            PlaceTarget place = paced(findBestPlace(player, targets), targets);
            if (place != null && doPlace(player, place, false)) {
                placeTimerMs = System.currentTimeMillis();
                notePlaced(place);
            }
        }
    }

    /** LocalPlayer.tick HEAD. */
    void preTick() {
        committedPlaceInFlight = false;
        LocalPlayer player = MC.player;
        if (!ready(player) || busy(player)) {
            pendingPlacement = false;
            return;
        }
        if (AutoMace.engaged()) {
            lastBestDamage = 0f;
            pendingPlacement = false;
            return;
        }
        ageCrystalPlaces(player);
        updateSeeThrough();
        boolean antiChineseReady = module.grimAntiChinese.get() && enemyNearby(player, module.grimAntiChineseEnemyRange.getDouble());
        boolean broke = false;
        if (breakReady()) {
            EndCrystal target = findBestCrystal(player, collectTargets(player, 15.0));
            if (target == null) target = findDefenseCrystal(player);
            if (target != null) {
                breakCrystal(player, target);
                breakTimerMs = System.currentTimeMillis();
                broke = true;
            }
        }
        if (!broke && antiChineseReady && breakReady()) {
            EndCrystal target = findAntiChineseCrystal(player);
            if (target != null) {
                breakCrystal(player, target);
                breakTimerMs = System.currentTimeMillis();
            }
        }

        List<TargetCache> targets = collectTargets(player, 18.0);
        boolean canPlace = module.place.get() && System.currentTimeMillis() - placeTimerMs >= placeDelayFor(targets);
        PlaceTarget found = canPlace ? findBestPlace(player, targets) : null;
        // DamageSync holds a weak spot back; the base and AntiChinese still wait, as a spot exists.
        PlaceTarget crystalTarget = paced(found, targets);
        boolean waiting = committedPlaceInFlight || (!canPlace && isCommittedPlaceInFlight(activePlaceBase));
        // BasePlace only when no obsidian spot is good enough; the crystal goes on the new base in a later tick.
        PlaceTarget baseTarget = module.basePlace.get() && canPlace && !waiting && found == null
                && !targets.isEmpty() && canRetryBase(player, targets) ? findBestBasePlace(player, targets) : null;
        PlaceTarget antiChinese = !waiting && baseTarget == null && found == null && antiChineseReady && canPlace ? findAntiChinesePlace(player) : null;
        pendingPlacement = canPlace && !waiting && (crystalTarget != null || baseTarget != null || antiChinese != null);

        boolean placed = false;
        if (baseTarget != null) {
            if (doBasePlace(player, baseTarget)) {
                baseTimerMs = System.currentTimeMillis();
                lastForcedBase = baseTarget.base();
                placed = true;
            }
        } else if (crystalTarget != null && doPlace(player, crystalTarget, false)) {
            placeTimerMs = System.currentTimeMillis();
            notePlaced(crystalTarget);
            placed = true;
        }
        if (!placed && antiChinese != null && doPlace(player, antiChinese, false)) {
            placeTimerMs = System.currentTimeMillis();
        }    }

    /** The item's slot: the hotbar, then with AutoCrystal's Inventory (Swap not None) the main inventory. */
    private int itemSlot(LocalPlayer player, net.minecraft.world.item.Item item) {
        return findSlot(slot -> player.getInventory().getItem(slot).is(item),
                module.inventory.get() && module.swap.get() != SwapMode.None);
    }

    /**
     * The first slot that matches: hotbar 0-8, then only with {@code inventory} the main inventory 9-35; -1 for none.
     * Package-private for the tests (@VisibleForTesting).
     */
    static int findSlot(IntPredicate matches, boolean inventory) {
        int end = inventory ? net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE : net.minecraft.world.entity.player.Inventory.getSelectionSize();
        for (int slot = 0; slot < end; slot++) {
            if (matches.test(slot)) return slot;
        }
        return -1;
    }

    /**
     * Runs {@code place} with {@code slot}'s item reachable from the held slot: a hotbar slot as it is, a main inventory
     * slot Alt-swapped into the held slot around it (one pair), so OffhandPlacer never sends a 9-35 slot. False when
     * that swap is refused; the caller checked {@link InventorySwap#ready}. For a main inventory slot the pair goes
     * out only when {@code wouldPlace} (OffhandPlacer's own precheck) says the place will happen: a decline leaves
     * {@code sent} false and returns true, the same as a declined hotbar place, without two empty clicks.
     */
    private static boolean withSlot(LocalPlayer player, int slot, BooleanSupplier wouldPlace, IntPredicate place, boolean[] sent) {
        if (!InventorySwap.fromInventory(slot)) {
            sent[0] = place.test(slot);
            return true;
        }
        if (!wouldPlace.getAsBoolean()) {
            sent[0] = false;
            return true;
        }
        int held = player.getInventory().getSelectedSlot();
        return HotbarSwap.run(SwapMode.Alt, slot, () -> sent[0] = place.test(held));
    }

    private boolean doBasePlace(LocalPlayer player, PlaceTarget target) {
        int slot = itemSlot(player, Items.OBSIDIAN);
        // Not ready: false, so BasePlaceDelay is not started and the next tick tries again.
        if (slot < 0 || !InventorySwap.ready(player, slot)) return false;
        boolean[] sent = {false};
        boolean air = module.basePlaceAir.get();
        return withSlot(player, slot, () -> OffhandPlacer.canPlaceBase(player, target.base(), air),
                s -> OffhandPlacer.placeBase(player, target.base(), s, air), sent) && sent[0];
    }

    /** True when the place turn is used (the timer starts); false, sending nothing, while a main inventory click waits. */
    private boolean doPlace(LocalPlayer player, PlaceTarget target, boolean trustBase) {
        if (busy(player)) return true;
        int slot = itemSlot(player, Items.END_CRYSTAL);
        if (slot < 0) {
            lastBestDamage = 0f;
            return true;
        }
        if (!InventorySwap.ready(player, slot)) return false;
        if (!module.placeRate.allows(System.currentTimeMillis(), module.placeLimit.getInt())) return false;
        lastBestDamage = target.damage();
        boolean[] placedNow = {false};
        // OffhandPlace's two swaps count against the server's click limit: once that is spent (or a swap sequence
        // already went out this tick), the crystal goes through the hotbar instead of waiting for the window to clear.
        boolean offhand = module.grimOffhandPlace.get() && OffhandPlacer.offhandPlaceReady(player);
        if (!withSlot(player, slot, () -> OffhandPlacer.canPlaceCrystal(player, target.base(), trustBase, offhand), s -> offhand
                ? OffhandPlacer.placeCrystalOffhand(player, target.base(), s, trustBase)
                : OffhandPlacer.placeCrystal(player, target.base(), s, trustBase), placedNow)) return false;
        boolean sent = placedNow[0];
        if (sent) {
            long now = System.currentTimeMillis();
            crystalPlaces.put(target.base().above().asLong(), now);
            pendingPlaces.put(target.base().above().asLong(), now);
            module.placeRate.placed(now);
            module.showGrim(target.base(), target.damage());
            CombatLogger.acPlace(target.base(), net.minecraft.core.Direction.UP, target.damage(), 0, player.getYRot(), player.getXRot());
        }
        return true;
    }

    private void breakCrystal(LocalPlayer player, EndCrystal crystal) {
        Vec3 eye = player.getEyePosition(1f);
        Vec3 hit = closestPoint(eye, crystal.getBoundingBox());
        float[] angles = RotationMath.rotation(eye.x, eye.y, eye.z, hit.x, hit.y, hit.z);
        if (!canBreak(player, crystal, angles[0], angles[1])) return;
        AimArbiter.silent(BREAK_PRIORITY, angles[0], angles[1]);
        MC.gameMode.attack(player, crystal);
        MC.getConnection().send(ServerboundPunchPacket.INSTANCE);
        baseTimerMs = System.currentTimeMillis();
        CombatLogger.acAttack(crystal.getId(), crystal.blockPosition(), System.currentTimeMillis() - breakTimerMs);
    }

    private static boolean canBreak(LocalPlayer player, EndCrystal crystal, float yaw, float pitch) {
        AABB box = crystal.getBoundingBox();
        Vec3 eye = bestReachEye(player, box);
        return box.contains(eye) || box.clip(eye, eye.add(OffhandPlacer.look(yaw, pitch).scale(3.0))).isPresent();
    }

    private EndCrystal findBestCrystal(LocalPlayer player, List<TargetCache> targets) {
        EndCrystal best = null;
        float bestDamage = 0f;
        float health = player.getHealth() + player.getAbsorptionAmount();
        for (Entity entity : MC.level.getEntities(null, player.getBoundingBox().inflate(5.0))) {
            if (!(entity instanceof EndCrystal crystal)) continue;
            AABB box = crystal.getBoundingBox();
            if (distSqToBox(bestReachEye(player, box), box) > BREAK_RANGE_SQ) continue;
            Vec3 position = crystal.position();
            if (!anyTargetWithin(targets, position) || !selfDamageOk(player, position, null, health)) continue;
            float total = totalDamage(targets, position, null, false);
            if (total > bestDamage) {
                bestDamage = total;
                best = crystal;
            }
        }
        lastBestDamage = bestDamage;
        return best;
    }

    /** Sum over the targets the spot passes the dynamic minimum for; 0 when none. {@code bound}: full exposure. */
    private float totalDamage(List<TargetCache> targets, Vec3 center, BlockPos phantom, boolean bound) {
        float total = 0f;
        for (TargetCache target : targets) {
            if (target.pos().distanceToSqr(center) > MAX_DAMAGE_DIST_SQ) continue;
            float damage = bound ? maxDamage(target, center) : calcDamage(target, center, phantom);
            if (damage >= dynamicMin(target)) total += damage;
        }
        return total;
    }

    private PlaceTarget findBestPlace(LocalPlayer player, List<TargetCache> targets) {
        Vec3 eye = player.getEyePosition(1f);
        BlockPos origin = player.blockPosition();
        long now = System.currentTimeMillis();
        boolean end = MC.level.dimension().equals(Level.END);
        float health = player.getHealth() + player.getAbsorptionAmount();
        MutableBlockPos cursor = new MutableBlockPos();
        candidates.clear();

        for (int x = -6; x <= 6; x++) {
            for (int y = -6; y <= 6; y++) {
                for (int z = -6; z <= 6; z++) {
                    if (x * x + y * y + z * z > 36) continue;
                    cursor.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                    BlockState baseState = MC.level.getBlockState(cursor);
                    if (!baseState.is(Blocks.OBSIDIAN) && !baseState.is(Blocks.BEDROCK)) continue;
                    BlockPos base = cursor.immutable();
                    BlockPos air = base.above();
                    BlockState airState = MC.level.getBlockState(air);
                    if ((!airState.isAir() && !(airState.is(Blocks.FIRE) && end)) || distSqToBox(eye, new AABB(air)) > PLACE_RANGE_SQ) continue;
                    Vec3 center = new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
                    AABB crystalBox = new AABB(center.x - 1.0, center.y, center.z - 1.0, center.x + 1.0, center.y + 2.0, center.z + 1.0);
                    if (distSqToBox(bestReachEye(player, crystalBox), crystalBox) > BREAK_RANGE_SQ) continue;
                    float bound = totalDamage(targets, center, null, true);
                    if (bound > 0f) candidates.add(new PlaceCandidate(base, air, center, bound));
                }
            }
        }
        if (candidates.isEmpty()) return null;
        candidates.sort((a, b) -> Float.compare(b.bound(), a.bound()));

        PlaceTarget best = null;
        PlaceTarget incumbent = null;
        boolean incumbentInFlight = false;
        PlaceTarget bestInFlight = null;
        long window = placePendingMs();
        for (PlaceCandidate candidate : candidates) {
            if (OffhandPlacer.crystalBlocked(candidate.airPos()) || !selfDamageOk(player, candidate.center(), null, health)) continue;
            float total = totalDamage(targets, candidate.center(), null, false);
            if (total <= 0f) continue;
            Long placed = pendingPlaces.get(candidate.airPos().asLong());
            boolean inFlight = placed != null && now - placed < window;
            PlaceTarget target = new PlaceTarget(candidate.base(), total);
            if (candidate.base().equals(activePlaceBase)) {
                incumbent = target;
                incumbentInFlight = inFlight;
            }
            if (inFlight) {
                if (bestInFlight == null || total > bestInFlight.damage()) bestInFlight = target;
            } else if (best == null || total > best.damage()) {
                best = target;
            }
        }
        if (incumbent != null) {
            activePlaceBase = incumbent.base();
            if (incumbentInFlight) {
                committedPlaceInFlight = true;
                return null;
            }
            return incumbent;
        }
        if (best == null) {
            activePlaceBase = null;
            return bestInFlight;
        }
        activePlaceBase = best.base();
        return best;
    }

    /**
     * BasePlace, when no obsidian or bedrock spot is good enough: the replaceable block where obsidian would hold the
     * crystal that hurts the targets most, by the same minimum as any place. The base goes no higher than 1.5 over a
     * target's feet, with the crystal's room free, and with a block to place it on unless Air.
     */
    private PlaceTarget findBestBasePlace(LocalPlayer player, List<TargetCache> targets) {
        Vec3 eye = player.getEyePosition(1f);
        Vec3 feet = player.position();
        float health = player.getHealth() + player.getAbsorptionAmount();
        boolean air = module.basePlaceAir.get();
        BlockPos origin = player.blockPosition();
        PlaceTarget best = null;
        for (int dx = -6; dx <= 6; dx++) {
            for (int dy = -6; dy <= 6; dy++) {
                for (int dz = -6; dz <= 6; dz++) {
                    if (dx * dx + dy * dy + dz * dz > 36) continue;
                    BlockPos base = origin.offset(dx, dy, dz);
                    if (!lowEnough(targets, base)) continue;
                    BlockPos crystalPos = base.above();
                    if (!MC.level.getBlockState(crystalPos).isAir() || OffhandPlacer.crystalBlocked(crystalPos)) continue;
                    if (feet.distanceToSqr(Vec3.atCenterOf(base)) > PLACE_RANGE_SQ || distSqToBox(eye, new AABB(crystalPos)) > PLACE_RANGE_SQ) continue;
                    if (!OffhandPlacer.canPlace(player, base, air) || touchesTarget(targets, new AABB(base))) continue;
                    Vec3 center = new Vec3(crystalPos.getX() + 0.5, crystalPos.getY(), crystalPos.getZ() + 0.5);
                    AABB crystalBox = new AABB(center.x - 1.0, center.y, center.z - 1.0, center.x + 1.0, center.y + 2.0, center.z + 1.0);
                    if (distSqToBox(bestReachEye(player, crystalBox), crystalBox) > BREAK_RANGE_SQ || !anyTargetWithin(targets, center)) continue;
                    float bound = totalDamage(targets, center, null, true);
                    if (bound <= 0f || (best != null && bound <= best.damage())) continue;
                    float total = totalDamage(targets, center, base, false);
                    if (total <= 0f || (best != null && total <= best.damage()) || !selfDamageOk(player, center, base, health)) continue;
                    best = new PlaceTarget(base, total);
                }
            }
        }
        return best;
    }

    /** Zio's rule: a new base no higher than 1.5 over a target's feet. */
    private static boolean lowEnough(List<TargetCache> targets, BlockPos base) {
        for (TargetCache target : targets) {
            if (base.getY() <= target.pos().y + 1.5) return true;
        }
        return false;
    }

    private static boolean touchesTarget(List<TargetCache> targets, AABB block) {
        for (TargetCache target : targets) {
            if (target.box().intersects(block)) return true;
        }
        return false;
    }

    /**
     * A new base waits while the last one still holds a good spot (its crystal comes next), and else for Delay, at
     * least a tick, since the last base placed or crystal hit.
     */
    private boolean canRetryBase(LocalPlayer player, List<TargetCache> targets) {
        BlockPos last = lastForcedBase;
        if (last != null) {
            BlockState state = MC.level.getBlockState(last);
            BlockPos crystalPos = last.above();
            Vec3 center = new Vec3(crystalPos.getX() + 0.5, crystalPos.getY(), crystalPos.getZ() + 0.5);
            if ((state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK)) && MC.level.getBlockState(crystalPos).isAir()
                    && !OffhandPlacer.crystalBlocked(crystalPos)
                    && distSqToBox(player.getEyePosition(1f), new AABB(crystalPos)) <= PLACE_RANGE_SQ
                    && totalDamage(targets, center, null, false) > 0f) {
                return false;
            }
        }
        return System.currentTimeMillis() - baseTimerMs >= Math.max(50L, module.basePlaceDelay.getInt());
    }

    private static boolean valid(LocalPlayer player, Player other) {
        return other != player && !other.isSpectator() && !Manager.FRIEND.contains(other.getGameProfile().name());
    }

    private static boolean burrowBlock(BlockState state) {
        return state.is(Blocks.REDSTONE_BLOCK) || state.is(Blocks.PISTON) || state.is(Blocks.STICKY_PISTON)
                || state.is(Blocks.PISTON_HEAD) || state.is(Blocks.MOVING_PISTON);
    }

    private boolean nearBurrowBlock(LocalPlayer player, Vec3 center) {
        double rangeSq = module.grimAntiChineseRange.getDouble() * module.grimAntiChineseRange.getDouble();
        Vec3 position = player.position();
        MutableBlockPos cursor = new MutableBlockPos();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    int x = Mth.floor(center.x) + dx;
                    int y = Mth.floor(center.y) + dy;
                    int z = Mth.floor(center.z) + dz;
                    double ox = x + 0.5 - center.x;
                    double oy = y + 0.5 - center.y;
                    double oz = z + 0.5 - center.z;
                    if (ox * ox + oy * oy + oz * oz > ANTI_CHINESE_RADIUS_SQ || position.distanceToSqr(x + 0.5, y + 0.5, z + 0.5) > rangeSq) continue;
                    cursor.set(x, y, z);
                    if (burrowBlock(MC.level.getBlockState(cursor))) return true;
                }
            }
        }
        return false;
    }

    private boolean adjacentToBurrow(LocalPlayer player, BlockPos air) {
        double rangeSq = module.grimAntiChineseRange.getDouble() * module.grimAntiChineseRange.getDouble();
        Vec3 position = player.position();
        MutableBlockPos cursor = new MutableBlockPos();
        for (int[] offset : FACE_OFFSETS) {
            int x = air.getX() + offset[0];
            int y = air.getY() + offset[1];
            int z = air.getZ() + offset[2];
            if (position.distanceToSqr(x + 0.5, y + 0.5, z + 0.5) > rangeSq) continue;
            cursor.set(x, y, z);
            if (burrowBlock(MC.level.getBlockState(cursor))) return true;
        }
        return false;
    }

    private static boolean enemyNearby(LocalPlayer player, double range) {
        for (Entity entity : MC.level.getEntities(player, player.getBoundingBox().inflate(range))) {
            if (entity instanceof Player other && valid(player, other) && player.distanceToSqr(other) <= range * range) return true;
        }
        return false;
    }

    private PlaceTarget findAntiChinesePlace(LocalPlayer player) {
        Vec3 eye = player.getEyePosition(1f);
        BlockPos origin = player.blockPosition();
        long now = System.currentTimeMillis();
        boolean end = MC.level.dimension().equals(Level.END);
        float health = player.getHealth() + player.getAbsorptionAmount();
        PlaceTarget best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int x = -6; x <= 6; x++) {
            for (int y = -6; y <= 6; y++) {
                for (int z = -6; z <= 6; z++) {
                    if (x * x + y * y + z * z > 36) continue;
                    BlockPos base = origin.offset(x, y, z);
                    BlockState baseState = MC.level.getBlockState(base);
                    if (!baseState.is(Blocks.OBSIDIAN) && !baseState.is(Blocks.BEDROCK)) continue;
                    BlockPos air = base.above();
                    BlockState airState = MC.level.getBlockState(air);
                    if ((!airState.isAir() && !(airState.is(Blocks.FIRE) && end)) || distSqToBox(eye, new AABB(air)) > PLACE_RANGE_SQ) continue;
                    Vec3 center = new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
                    AABB crystalBox = new AABB(center.x - 1.0, center.y, center.z - 1.0, center.x + 1.0, center.y + 2.0, center.z + 1.0);
                    if (distSqToBox(bestReachEye(player, crystalBox), crystalBox) > BREAK_RANGE_SQ) continue;
                    double distance = eye.distanceToSqr(center);
                    if (distance >= bestDistance || !adjacentToBurrow(player, air) || OffhandPlacer.crystalBlocked(air)) continue;
                    Long placed = pendingPlaces.get(air.asLong());
                    if (placed != null && now - placed < PENDING_MS) continue;
                    if (selfDamageOk(player, center, null, health)) {
                        bestDistance = distance;
                        best = new PlaceTarget(base, 0f);
                    }
                }
            }
        }
        return best;
    }

    /**
     * SelfDefense: the closest enemy crystal in reach that an enemy can explode and that does not kill you. GrimMaxSelf
     * keeps AutoCrystal off it otherwise, since one next to you always deals more, so the enemy chose when it went off
     * (fight log: 8% of the enemy crystals within 4 blocks hit, Hachimi 21-35%).
     */
    private EndCrystal findDefenseCrystal(LocalPlayer player) {
        if (!module.grimSelfDefense.get()) return null;
        float health = player.getHealth() + player.getAbsorptionAmount();
        EndCrystal best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity entity : MC.level.getEntities(null, player.getBoundingBox().inflate(5.0))) {
            if (!(entity instanceof EndCrystal crystal) || !crystal.isAlive() || deadIds.contains(crystal.getId())) continue;
            AABB box = crystal.getBoundingBox();
            if (distSqToBox(bestReachEye(player, box), box) > BREAK_RANGE_SQ) continue;
            Vec3 position = crystal.position();
            if (!defends(true, ours(position), enemyCanHit(player, position), calcDamageSelf(player, position, null), health)) continue;
            double distance = player.distanceToSqr(crystal);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = crystal;
            }
        }
        return best;
    }

    /**
     * SelfDefense's rule: on, not one of our recent places, an enemy can explode it, and the blast leaves you over the
     * margin. Package-private for the tests (@VisibleForTesting).
     */
    static boolean defends(boolean enabled, boolean ours, boolean enemyCanHit, float self, float health) {
        return enabled && !ours && enemyCanHit && self + SELF_MARGIN < health;
    }

    /** One of our places of the last TRACK_MS. */
    private boolean ours(Vec3 crystal) {
        return crystalPlaces.containsKey(BlockPos.containing(crystal).asLong());
    }

    /** Some valid enemy's eye is within ENEMY_HIT_RANGE of the crystal. */
    private static boolean enemyCanHit(LocalPlayer player, Vec3 crystal) {
        for (Player other : MC.level.players()) {
            if (valid(player, other) && other.isAlive() && other.getEyePosition().distanceToSqr(crystal) <= ENEMY_HIT_RANGE * ENEMY_HIT_RANGE) return true;
        }
        return false;
    }

    private EndCrystal findAntiChineseCrystal(LocalPlayer player) {
        float health = player.getHealth() + player.getAbsorptionAmount();
        EndCrystal best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity entity : MC.level.getEntities(null, player.getBoundingBox().inflate(5.0))) {
            if (!(entity instanceof EndCrystal crystal)) continue;
            AABB box = crystal.getBoundingBox();
            if (distSqToBox(bestReachEye(player, box), box) > BREAK_RANGE_SQ) continue;
            Vec3 position = crystal.position();
            if (!nearBurrowBlock(player, position) || !selfDamageOk(player, position, null, health)) continue;
            double distance = player.distanceToSqr(crystal);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = crystal;
            }
        }
        return best;
    }

    private List<TargetCache> collectTargets(LocalPlayer player, double radius) {
        List<TargetCache> out = new ArrayList<>();
        for (Entity entity : MC.level.getEntities(player, player.getBoundingBox().inflate(radius))) {
            if (!(entity instanceof Player other) || other.isDeadOrDying() || deadIds.contains(entity.getId()) || !valid(player, other)) continue;
            int resistAmp = resistanceAmplifier(other);
            int protection = 0;
            if (!other.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) protection += 4;
            if (!other.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) protection += 4;
            if (!other.getItemBySlot(EquipmentSlot.LEGS).isEmpty()) protection += 8;
            if (!other.getItemBySlot(EquipmentSlot.FEET).isEmpty()) protection += 4;
            float armorPercent = CrystalRules.lowestArmorPercent(other);
            boolean facePlacing = module.facePlacing(other, other.getHealth() + other.getAbsorptionAmount(), armorPercent);
            out.add(new TargetCache(other.position(), other.getBoundingBox(), other.getHealth(), other.getAbsorptionAmount(),
                    armorPercent, facePlacing,
                    (float) other.getAttributeValue(Attributes.ARMOR), (float) other.getAttributeValue(Attributes.ARMOR_TOUGHNESS),
                    resistAmp >= 0 ? Math.max(0f, 1f - 0.2f * (resistAmp + 1)) : 1f, protection, detectResistance(other)));
        }
        return out;
    }

    private int resistanceAmplifier(LivingEntity living) {
        MobEffectInstance real = living.getEffect(MobEffects.RESISTANCE);
        if (real != null) return real.getAmplifier();
        if (!module.grimAssumeResistance.get()) return -1;
        long now = System.currentTimeMillis();
        int assumed = module.grimAssumedLevel.getInt() - 1;
        if (hasResistanceParticle(living)) {
            resistanceSeen.put(living.getId(), now);
            return assumed;
        }
        long last = resistanceSeen.getOrDefault(living.getId(), 0L);
        return last != 0L && now - last <= module.grimResistanceHold.getInt() ? assumed : -1;
    }

    private boolean detectResistance(LivingEntity living) {
        if (living.getEffect(MobEffects.RESISTANCE) != null) return true;
        long now = System.currentTimeMillis();
        if (hasResistanceParticle(living)) {
            resistanceSeen.put(living.getId(), now);
            return true;
        }
        long last = resistanceSeen.getOrDefault(living.getId(), 0L);
        return last != 0L && now - last <= Math.max(module.grimResistanceHold.getInt(), 250);
    }

    private int placeDelayFor(List<TargetCache> targets) {
        int base = module.placeDelay.getInt();
        if (!module.grimTurtleDetect.get()) return base;
        for (TargetCache target : targets) {
            if (target.resistant()) return Math.max(base, (int) Math.round(1000.0 / Math.max(0.1, module.grimTurtleCps.getDouble())));
        }
        return base;
    }

    private static boolean hasResistanceParticle(LivingEntity living) {
        int reference = resistanceRgb();
        if (reference < 0) return false;
        for (ParticleOptions particle : living.getEntityData().get(LivingEntityEffectParticlesAccessor.vanita$dataEffectParticles())) {
            if (particle instanceof ColorParticleOption color && rgbOf(color) == reference) return true;
        }
        return false;
    }

    private static int resistanceRgb() {
        if (resistanceRgb == Integer.MIN_VALUE) {
            resistanceRgb = new MobEffectInstance(MobEffects.RESISTANCE).getParticleOptions() instanceof ColorParticleOption color ? rgbOf(color) : -1;
        }
        return resistanceRgb;
    }

    private static int rgbOf(ColorParticleOption color) {
        return Math.round(color.getRed() * 255f) << 16 | Math.round(color.getGreen() * 255f) << 8 | Math.round(color.getBlue() * 255f);
    }

    private void updateSeeThrough() {
        seeThrough.clear();
        boolean antiSurround = module.antiSurround.get() || module.grimAntiSurround.get();
        if (antiSurround) {
            double minProgress = module.antiSurround.get() ? module.antiSurroundCompletion.getInt() / 100.0 : module.grimAntiSurroundCompletion.getInt() / 100.0;
            Speedmine.MineView primary = Speedmine.primary();
            if (primary != null && (primary.instant() || primary.progress01() * Speedmine.primaryThreshold() >= minProgress)) seeThrough.add(primary.pos());
            Speedmine.MineView secondary = Speedmine.secondary();
            if (secondary != null && secondary.progress01() >= minProgress) seeThrough.add(secondary.pos());
        }
        if (MC.player != null && MC.level != null) {
            BlockPos feet = BlockPos.containing(MC.player.getX(), MC.player.getY(), MC.player.getZ());
            BlockState feetState = MC.level.getBlockState(feet);
            if (!feetState.isAir() && !feetState.canBeReplaced()) seeThrough.add(feet);
            BlockPos head = BlockPos.containing(MC.player.getX(), MC.player.getEyeY(), MC.player.getZ());
            BlockState headState = MC.level.getBlockState(head);
            if (!headState.isAir() && !headState.canBeReplaced()) seeThrough.add(head);
        }
    }

    private static boolean anyTargetWithin(List<TargetCache> targets, Vec3 center) {
        for (TargetCache target : targets) {
            if (target.pos().distanceToSqr(center) <= MAX_DAMAGE_DIST_SQ) return true;
        }
        return false;
    }

    private static double distSqToBox(Vec3 point, AABB box) {
        double dx = point.x < box.minX ? box.minX - point.x : (point.x > box.maxX ? point.x - box.maxX : 0.0);
        double dy = point.y < box.minY ? box.minY - point.y : (point.y > box.maxY ? point.y - box.maxY : 0.0);
        double dz = point.z < box.minZ ? box.minZ - point.z : (point.z > box.maxZ ? point.z - box.maxZ : 0.0);
        return dx * dx + dy * dy + dz * dz;
    }

    private static int currentPing() {
        if (MC.getConnection() == null || MC.player == null) return 0;
        PlayerInfo info = MC.getConnection().getPlayerInfo(MC.player.getUUID());
        return info != null && info.getLatency() > 0 ? info.getLatency() : 0;
    }

    private static long placePendingMs() {
        return Math.min(400L, Math.max(80L, currentPing() * 2L + 60L));
    }

    private boolean isCommittedPlaceInFlight(BlockPos base) {
        if (base == null) return false;
        Long placed = pendingPlaces.get(base.above().asLong());
        return placed != null && System.currentTimeMillis() - placed < placePendingMs();
    }

    private void ageCrystalPlaces(LocalPlayer player) {
        long now = System.currentTimeMillis();
        crystalPlaces.values().removeIf(placed -> now - placed > TRACK_MS);
        pendingPlaces.values().removeIf(placed -> now - placed > TRACK_MS);
        if (player.tickCount % 100 == 0) deadIds.clear();
    }

    private float calcDamage(TargetCache target, Vec3 explosion, BlockPos phantom) {
        double distance = target.pos().distanceTo(explosion);
        return distance > 12.0 ? 0f : targetDamage(target, distance, exposure(explosion, target.box(), phantom));
    }

    private float maxDamage(TargetCache target, Vec3 explosion) {
        double distance = target.pos().distanceTo(explosion);
        return distance > 12.0 ? 0f : targetDamage(target, distance, 1.0);
    }

    private static float targetDamage(TargetCache target, double distance, double exposure) {
        double impact = (1.0 - distance / 12.0) * exposure;
        if (exposure <= 0.0 || impact <= 0.0) return 0f;
        float damage = armorAbsorb(baseDamage(impact), target.armor(), target.toughness()) * target.resistMult();
        return Math.max(CombatRules.getDamageAfterMagicAbsorb(damage, target.protPoints()), 0f);
    }

    private static float maxDamageSelf(LocalPlayer player, Vec3 explosion) {
        double distance = player.position().distanceTo(explosion);
        return distance > 12.0 ? 0f : selfDamage(player, distance, 1.0);
    }

    private float calcDamageSelf(LocalPlayer player, Vec3 explosion, BlockPos phantom) {
        double distance = player.position().distanceTo(explosion);
        return distance > 12.0 ? 0f : selfDamage(player, distance, exposure(explosion, player.getBoundingBox(), phantom));
    }

    private static float selfDamage(LocalPlayer player, double distance, double exposure) {
        double impact = (1.0 - distance / 12.0) * exposure;
        if (exposure <= 0.0 || impact <= 0.0) return 0f;
        float damage = armorAbsorb(baseDamage(impact), (float) player.getAttributeValue(Attributes.ARMOR), (float) player.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        MobEffectInstance resistance = player.getEffect(MobEffects.RESISTANCE);
        if (resistance != null) damage *= 1f - 0.2f * (resistance.getAmplifier() + 1);
        int epf = 0;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            epf += MaceUtil.level(stack, Enchantments.PROTECTION);
            epf += 2 * MaceUtil.level(stack, Enchantments.BLAST_PROTECTION);
        }
        return Math.max(CombatRules.getDamageAfterMagicAbsorb(damage, Math.min(epf, 20)), 0f);
    }

    private static float baseDamage(double impact) {
        float damage = (float) ((impact * impact + impact) / 2.0 * 7.0 * 12.0 + 1.0);
        return switch (MC.level.getDifficulty()) {
            case EASY -> Math.min(damage / 2f + 1f, damage);
            case HARD -> damage * 1.5f;
            default -> damage;
        };
    }

    private boolean selfDamageOk(LocalPlayer player, Vec3 center, BlockPos phantom, float health) {
        float maxSelf = module.grimMaxSelf.getFloat();
        float optimistic = maxDamageSelf(player, center);
        if (optimistic <= maxSelf && optimistic + SELF_MARGIN < health) return true;
        float real = calcDamageSelf(player, center, phantom);
        return real <= maxSelf && real + SELF_MARGIN < health;
    }

    private static float armorAbsorb(float damage, float armor, float toughness) {
        float i = 2f + toughness / 4f;
        float j = Mth.clamp(armor - damage / i, armor * 0.2f, 20f);
        return damage * (1f - j / 25f);
    }

    private double exposure(Vec3 source, AABB box, BlockPos phantom) {
        int steps = 2;
        int total = 0;
        int open = 0;
        for (int x = 0; x <= steps; x++) {
            for (int y = 0; y <= steps; y++) {
                for (int z = 0; z <= steps; z++) {
                    Vec3 point = new Vec3(box.minX + box.getXsize() * x / steps, box.minY + box.getYsize() * y / steps, box.minZ + box.getZsize() * z / steps);
                    if (raycast(point, source, phantom) == null) open++;
                    total++;
                }
            }
        }
        return (double) open / total;
    }

    private BlockHitResult raycast(Vec3 from, Vec3 to, BlockPos phantom) {
        return BlockGetter.traverseBlocks(from, to, this, (self, pos) -> {
            if (phantom != null && pos.equals(phantom)) return Shapes.block().clip(from, to, pos);
            if (self.seeThrough.contains(pos)) return null;
            BlockState state = MC.level.getBlockState(pos);
            if (state.isAir()) return null;
            VoxelShape shape = state.getCollisionShape(MC.level, pos);
            return shape.isEmpty() ? null : shape.clip(from, to, pos);
        }, self -> null);
    }

    /**
     * The least damage a crystal must deal the target: AutoCrystal's FacePlace rules (0.6 while faceplacing), else
     * GrimMinDamage, or the target's whole health when that is less.
     */
    private double dynamicMin(TargetCache target) {
        if (target.facePlacing()) return CrystalRules.FACE_DAMAGE;
        return Math.min(module.grimMinDamage.getDouble(), target.hp() + target.abs());
    }

    /**
     * DamageSync: a spot under GrimMinDamage waits since the last such place, 500 ms on a fresh target and less as
     * the most worn target's health and armor drop, down to PlaceDelay.
     */
    private PlaceTarget paced(PlaceTarget place, List<TargetCache> targets) {
        if (place == null || !synced(place)) return place;
        float wear = 0f;
        for (TargetCache target : targets) wear = Math.max(wear, CrystalRules.wear(target.hp() + target.abs(), target.armorPercent()));
        double fullSpeed = 1000.0 / Math.max(50, placeDelayFor(targets));
        return System.currentTimeMillis() - syncedPlaceMs >= 1000.0 / CrystalRules.syncSpeed(fullSpeed, wear) ? place : null;
    }

    private boolean synced(PlaceTarget place) {
        return CrystalRules.synced(module.damageSync.get(), place.damage(), module.grimMinDamage.getFloat());
    }

    private void notePlaced(PlaceTarget place) {
        if (synced(place)) syncedPlaceMs = System.currentTimeMillis();
    }

    private static Vec3 closestPoint(Vec3 eye, AABB box) {
        double x = Mth.clamp(eye.x, box.minX, box.maxX);
        double y = Mth.clamp(eye.y, box.minY, box.maxY);
        double z = Mth.clamp(eye.z, box.minZ, box.maxZ);
        if (Math.abs(x - box.minX) < 1.0E-9) x = Math.min(box.minX + 0.0625, box.maxX - 1.0E-9);
        else if (Math.abs(x - box.maxX) < 1.0E-9) x = Math.max(box.maxX - 0.0625, box.minX + 1.0E-9);
        if (Math.abs(z - box.minZ) < 1.0E-9) z = Math.min(box.minZ + 0.0625, box.maxZ - 1.0E-9);
        else if (Math.abs(z - box.maxZ) < 1.0E-9) z = Math.max(box.maxZ - 0.0625, box.minZ + 1.0E-9);
        return new Vec3(x, y, z);
    }

    private static Vec3 bestReachEye(LocalPlayer player, AABB box) {
        Vec3 base = player.getEyePosition(1f);
        float scale = (float) player.getAttributeValue(Attributes.SCALE);
        double standing = 1.62 * scale;
        double sneaking = 1.27 * scale;
        double swimming = 0.4 * scale;
        Vec3 position = player.position();
        Pose pose = player.getPose();
        double[] heights = pose == Pose.FALL_FLYING || pose == Pose.SPIN_ATTACK || pose == Pose.SWIMMING
                ? new double[]{swimming, standing, sneaking}
                : pose == Pose.CROUCHING ? new double[]{sneaking, standing, swimming} : new double[]{standing, sneaking, swimming};
        Vec3 best = base;
        double bestDistance = distSqToBox(base, box);
        for (double height : heights) {
            Vec3 eye = new Vec3(position.x, position.y + height, position.z);
            double distance = distSqToBox(eye, box);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = eye;
            }
        }
        return best;
    }
}
