package vanita.client.impl.modules.categories.combat;

import vanita.client.impl.modules.categories.misc.MultiTask;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.Setting;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.combat.EntityIds;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.world.BlockPlacer;
import vanita.client.impl.util.world.StrictFaces;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * A module that places blocks at spots it picks each tick (Mio's Delay): Surround, AutoTrap, HoleFill... The blocks
 * go at the end of LocalPlayer.tick, after this tick's movement packet, up to BPT per round with one swap. Shared
 * options: Delay, BPT, Swap, Inventory, AirPlace, StrictDirection, Raytrace, Rotate, Attack, AutoDisable and Render.
 */
public abstract class PlaceModule extends Module {
    private static final List<PlaceModule> ALL = new CopyOnWriteArrayList<>();

    /** The obsidian-like blocks: any block this blast resistant when there is no obsidian. */
    private static final float MIN_RESISTANCE = 600f;
    /** The same crystal is hit, and the same spot clicked for the same hit, at most this often. */
    private static final long ATTACK_MS = 100L;
    /** An incoming crystal not handled after this long is dropped: its removal came first or the world changed. */
    private static final long INCOMING_MS = 500L;
    /** A spawned crystal this close to a spot is hit at once. */
    private static final double CRYSTAL_NEAR = 2.0;
    /** Rising this far above the ground you stood on counts as a jump. */
    private static final double JUMP_HEIGHT = 0.4;
    /** A server correction moving you this far is a rubberband. */
    private static final double RUBBERBAND = 1.0;
    /** A server move this far is a teleport. */
    private static final double TELEPORT = 3.0;

    public final NumberSetting delay;
    public final NumberSetting blocksPerTick;
    public final EnumSetting<SwapMode> swap;
    public final BooleanSetting inventory;
    public final BooleanSetting airPlace;
    public final BooleanSetting strictDirection;
    public final BooleanSetting raytrace;
    public final BooleanSetting rotate;
    public final BooleanSetting attack;

    public final BooleanSetting autoDisable;
    public final BooleanSetting jump;
    public final BooleanSetting chorus;
    public final BooleanSetting pearl;
    public final BooleanSetting rubberBand;

    public final BooleanSetting render;
    public final ColorSetting fill;
    public final ColorSetting outline;
    public final NumberSetting lineWidth;
    public final BooleanSetting fade;
    public final NumberSetting fadeTime;

    private final Set<Setting<?>> hidden = new HashSet<>();

    private ClientLevel level;
    /** The height of the ground you last stood on, for Jump. */
    private double groundY;
    /** The server moved you (explosion, knockback, correction) and you have not landed since: not a jump. */
    private boolean pushed;
    private long lastRound;
    private long lastAttack;
    /** Crystals just hit, by ID: the server kills them before the click sent after the hit, so they block nothing. */
    private final Map<Integer, Long> hits = new HashMap<>();
    /**
     * Crystals whose spawn packet is in but not yet handled on the client thread, by ID. A round that started before
     * they were handled would place into them (fight log: the enemy's crystal spawned 2 ms before Surround clicked its
     * spot, and the block came back as air). Written on the network thread.
     */
    private final Map<Integer, Incoming> incoming = new ConcurrentHashMap<>();
    /** Spots just clicked: one the client could not fill itself (a crystal in it) stays empty until the server answers. */
    private final Map<BlockPos, Long> clicked = new HashMap<>();
    /** Placed blocks and when, for Render. */
    private final Map<BlockPos, Long> placed = new HashMap<>();
    /** Set off the client thread (packets), acted on in the tick. */
    private volatile String disableReason;
    /** Last tick you were eating a chorus fruit, for Chorus. */
    private boolean eatingChorus;
    private boolean toldEmpty;

    /** {@code jumpDefault}: whether AutoDisable's Jump starts on. */
    protected PlaceModule(String name, String description, Category category, boolean jumpDefault) {
        super(name, description, category);
        delay = num("Delay", "Time between rounds of placing", 0, 250, 50, 5, null, null).withSuffix("ms");
        blocksPerTick = num("BPT", "Blocks placed in one tick", 1, 8, 8, 1, null, null);
        swap = enm("Swap", "How the blocks get into your hand", SwapMode.Silent);
        inventory = bool("Inventory", "Also takes blocks from the main inventory, swapping with Alt", true);
        airPlace = bool("AirPlace", "Places with nothing to click against; strict anticheats flag it", false);
        strictDirection = bool("StrictDirection", "Only clicks faces that look towards you", false);
        raytrace = bool("Raytrace", "Only clicks faces you can see", false);
        rotate = bool("Rotate", "Looks at each block before placing it", false);
        attack = bool("Attack", "Hits crystals in the way", true);

        autoDisable = bool("AutoDisable", "Turns off when you move away, respawn or change worlds", false);
        jump = bool("Jump", "When you jump or rise", jumpDefault).in(autoDisable);
        chorus = bool("Chorus", "When you eat a chorus fruit", false).in(autoDisable);
        pearl = bool("Pearl", "When you throw an ender pearl", false).in(autoDisable);
        rubberBand = bool("RubberBand", "When the server sets you back", false).in(autoDisable);

        render = bool("Render", "Shows the blocks as they are placed", false);
        fill = color("Fill", "Fill colour", new Color(189, 153, 255, 8), true).in(render);
        outline = color("Outline", "Outline colour", new Color(189, 153, 255, 91), true).in(render);
        lineWidth = num("LineWidth", "Outline width", 0.1, 3.0, 1.0, 0.1, null, null).in(render);
        fade = bool("Fade", "The boxes fade out", true).in(render);
        fadeTime = num("FadeTime", "How long a box stays", 0.1, 1.0, 1.0, 0.05, null, null).withSuffix("s").in(render);

        listen(PacketEvent.Receive.class, this::onReceive);
        listen(PacketEvent.Send.class, this::onSend);
        ALL.add(this);
    }

    // ---- What subclasses give ----

    /** The spots to fill this tick, in order; filled ones are skipped. */
    protected abstract List<BlockPos> positions(LocalPlayer player);

    /**
     * The slot of the block to place, from {@link BlockPlacer#findFirst}: obsidian, then (unless OnlyObby) any
     * blast-resistant block, in the hotbar before the main inventory, so a hotbar ender chest beats inventory
     * obsidian; {@link BlockPlacer#NONE} for none.
     */
    protected int blockSlot(LocalPlayer player) {
        Predicate<ItemStack> obsidian = stack -> stack.is(Items.OBSIDIAN);
        List<Predicate<ItemStack>> preferred = onlyObsidian() ? List.of(obsidian) : List.of(obsidian, PlaceModule::resistant);
        return BlockPlacer.findFirst(player, preferred, useInventory());
    }

    /**
     * Whether the block searches reach the main inventory: Inventory is on and Swap is not None, which only ever uses
     * what is held.
     */
    protected boolean useInventory() {
        return inventory.get() && swap.get() != SwapMode.None;
    }

    /** Only obsidian, no other blast resistant block. */
    protected boolean onlyObsidian() {
        return false;
    }

    /** What the out-of-blocks message calls the block. */
    protected String blockName() {
        return onlyObsidian() ? "obsidian" : "obsidian or blast resistant blocks";
    }

    /** Whether to place at all this tick, before anything else (eating, not in a hole...). */
    protected boolean active(LocalPlayer player) {
        return true;
    }

    /** Why AutoDisable should turn the module off this tick, beyond the shared reasons; null for no reason. */
    protected String autoDisableReason(LocalPlayer player) {
        return null;
    }

    /** Whether a block changing or a crystal spawning places at once, not at the next tick. */
    protected boolean sequential() {
        return false;
    }

    /** Whether a block changing may place now: Surround's Sequential Strict allows one such round per tick. */
    protected boolean sequentialReady() {
        return true;
    }

    /** After a round set off by a block changing; {@code placed}: whether it placed anything. */
    protected void sequentialDone(boolean placed) {
    }

    /** Whether this spot may get a support block when nothing is there to click against. */
    protected boolean supports(BlockPos pos) {
        return true;
    }

    /** Whether a support block may go in {@code support}: TNTAura keeps its TNT spot free. */
    protected boolean canSupport(BlockPos support) {
        return true;
    }

    /** How many of the spots to fill in one round: the rest are there in case the first ones cannot be filled. */
    protected int spotLimit() {
        return Integer.MAX_VALUE;
    }

    /** How many support blocks deep a spot with nothing to click against may go. */
    protected int supportDepth() {
        return 2;
    }

    protected void onPlaced(BlockPos pos) {
    }

    /** Every tick after the round of placing (or its Delay): TNTAura places and lights its TNT here. */
    protected void afterPlacing(LocalPlayer player) {
    }

    // ---- Setting layout ----

    /** Takes {@code settings} off the GUI and the config; they keep their default value and count as off. */
    protected final void hide(Setting<?>... settings) {
        for (Setting<?> setting : settings) {
            getSettings().remove(setting);
            hidden.add(setting);
        }
    }

    /** Moves the settings the subclass added (after the shared ones) in front of the shared ones, as Mio lists them. */
    protected final void ownSettingsFirst() {
        List<Setting<?>> settings = getSettings();
        int first = settings.indexOf(delay);
        int last = settings.indexOf(fadeTime);
        if (first < 0 || last < 0) return;
        List<Setting<?>> own = new ArrayList<>(settings.subList(last + 1, settings.size()));
        settings.subList(last + 1, settings.size()).clear();
        settings.addAll(first, own);
    }

    /** Moves {@code moved} right after {@code anchor}, e.g. a subclass's option under a shared group. */
    protected final void moveAfter(Setting<?> anchor, Setting<?>... moved) {
        List<Setting<?>> settings = getSettings();
        for (Setting<?> setting : moved) settings.remove(setting);
        int at = settings.indexOf(anchor) + 1;
        for (Setting<?> setting : moved) settings.add(at++, setting);
    }

    /** The setting is shown and on. */
    protected final boolean on(BooleanSetting setting) {
        return !hidden.contains(setting) && setting.get();
    }

    // ---- Lifecycle ----

    @Override
    public void onEnable() {
        level = MC.level;
        lastRound = 0;
        lastAttack = 0;
        pushed = false;
        hits.clear();
        incoming.clear();
        clicked.clear();
        placed.clear();
        disableReason = null;
        eatingChorus = false;
        toldEmpty = false;
        LocalPlayer player = MC.player;
        if (player != null) groundY = player.getY();
    }

    @Override
    public void onDisable() {
        hits.clear();
        incoming.clear();
        clicked.clear();
        placed.clear();
    }

    /** MixinLocalPlayer, end of LocalPlayer.sendChanges: this tick's movement packet is out. */
    public static void afterTickAll() {
        for (PlaceModule module : ALL) {
            if (module.isEnabled()) module.tickPlacing();
        }
    }

    private void tickPlacing() {
        LocalPlayer player = MC.player;
        if (!AutoCrystal.canAct(player)) return;
        if (MC.level != level) {
            if (on(autoDisable)) {
                disable("you changed worlds");
                return;
            }
            followWorld(player);
        }
        String reason = disableReason;
        if (reason != null) {
            disable(reason);
            return;
        }
        if (player.onGround()) {
            groundY = player.getY();
            pushed = false;
        }
        if (on(autoDisable) && on(jump) && !pushed && player.getY() - groundY > JUMP_HEIGHT) {
            disable("you jumped");
            return;
        }
        if (on(autoDisable) && on(chorus) && chorusEaten(player)) {
            disable("you ate a chorus fruit");
            return;
        }
        String ownReason = on(autoDisable) ? autoDisableReason(player) : null;
        if (ownReason != null) {
            disable(ownReason);
            return;
        }
        if (System.currentTimeMillis() - lastRound >= delay.getLong()) place(player);
        afterPlacing(player);
    }

    /** Without AutoDisable the module stays on in the new world; what it knew about the old one is dropped. */
    private void followWorld(LocalPlayer player) {
        level = MC.level;
        groundY = player.getY();
        pushed = false;
        hits.clear();
        incoming.clear();
        clicked.clear();
        placed.clear();
    }

    /** The chorus fruit you were eating last tick is eaten: you stopped using it with none left to use. */
    private boolean chorusEaten(LocalPlayer player) {
        boolean eating = player.isUsingItem() && player.getUseItem().is(Items.CHORUS_FRUIT);
        boolean done = eatingChorus && !eating && player.getUseItemRemainingTicks() <= 0;
        eatingChorus = eating;
        return done;
    }

    protected final void disable(String reason) {
        disableReason = null;
        ChatUtil.sendMessage(getName() + " off: " + reason);
        setEnabled(false);
    }

    // ---- Placing ----

    /** Hits a crystal in the way, then places up to BPT blocks with one swap, the hit spot included: the server takes them in order. */
    protected final boolean place(LocalPlayer player) {
        if (player.isPassenger() || player.isSleeping() || !active(player) || MultiTask.shouldPause(this)) return false;
        int slot = blockSlot(player);
        if (slot == BlockPlacer.NONE) {
            if (!toldEmpty) ChatUtil.sendMessage(getName() + ": no " + blockName() + " " + InventorySwap.where(useInventory()));
            toldEmpty = true;
            return false;
        }
        toldEmpty = false;
        ItemStack stack = BlockPlacer.stackAt(player, slot);
        List<BlockPos> spots = positions(player);
        if (spots.isEmpty()) return false;
        if (on(attack)) clearCrystals(player, spots);

        List<BlockPlacer.Placement> clicks = clicks(player, spots, stack);
        if (clicks.isEmpty()) return false;
        boolean swaps = slot >= 0 && slot != player.getInventory().getSelectedSlot();
        if (swaps && (!AutoCrystal.canSwapBesidesEating() || MultiTask.eatBlocksSwap(player))) return false;
        if (!InventorySwap.ready(player, slot)) return false;
        lastRound = System.currentTimeMillis();
        boolean[] any = {false};
        SwapMode mode = MultiTask.eatSafe(player, InventorySwap.mode(slot, swap.get()));
        boolean sent = HotbarSwap.run(mode, slot, () -> {
            int held = slot == BlockPlacer.OFFHAND ? BlockPlacer.OFFHAND : player.getInventory().getSelectedSlot();
            boolean rotated = false;
            for (BlockPlacer.Placement click : clicks) {
                if (on(rotate)) {
                    float[] face = AutoCrystal.sendable(player, aimAt(player, click.hit()));
                    AimArbiter.sendNow(face[0], face[1]);
                    rotated = true;
                }
                clicked.put(click.pos(), System.currentTimeMillis());
                boolean airClick = click.neighbor().equals(click.pos());
                boolean done = airClick && held != BlockPlacer.OFFHAND && AntiCheat.grimAirPlace()
                        ? BlockPlacer.placeFromOffhand(player, click)
                        : BlockPlacer.place(player, click, held);
                if (done) {
                    placed.put(click.pos(), System.currentTimeMillis());
                    MultiTask.notePlaced(click.pos());
                    onPlaced(click.pos());
                    any[0] = true;
                    CombatLogger.surroundPlace(click.pos(), click.face(), getName());
                }
            }
            // Hachimi's silent sync: the real look goes back now, not with the next movement packet.
            if (rotated && AntiCheat.snapBack()) AimArbiter.sendNow(player.getYRot(), player.getXRot());
        });
        if (sent && swaps) MultiTask.swappedWhileEating(player, mode, false);
        return any[0];
    }

    /**
     * The clicks to fill the empty spots, at most BPT: a spot nothing can be clicked against gets support blocks
     * first (or AirPlace). Each click is planned as if the earlier ones were already in.
     */
    private List<BlockPlacer.Placement> clicks(LocalPlayer player, List<BlockPos> spots, ItemStack stack) {
        List<BlockPlacer.Placement> out = new ArrayList<>();
        Set<BlockPos> planned = new LinkedHashSet<>();
        int max = blocksPerTick.getInt();
        long now = System.currentTimeMillis();
        int left = spotLimit();
        for (BlockPos pos : spots) {
            if (out.size() >= max || left <= 0) break;
            if (planned.contains(pos) || !player.level().getBlockState(pos).canBeReplaced()) continue;
            // A spot clicked a moment ago is on its way to being filled, so it counts.
            if (!clickDue(clicked.get(pos), lastAttack, now)) {
                left--;
                continue;
            }
            if (fill(player, pos, stack, planned, out, max, supports(pos) && !on(airPlace) ? supportDepth() : 0)) left--;
        }
        return out;
    }

    /** Plans {@code pos}, after up to {@code depth} levels of support blocks; false when it cannot be filled. */
    private boolean fill(LocalPlayer player, BlockPos pos, ItemStack stack, Set<BlockPos> planned,
                         List<BlockPlacer.Placement> out, int max, int depth) {
        if (out.size() >= max) return false;
        BlockPlacer.Placement click = plan(player, pos, stack, planned);
        if (click == null && depth > 0) {
            // Nothing to click against: a support next to it first, the one below preferred.
            for (Direction dir : SUPPORT_ORDER) {
                BlockPos support = pos.relative(dir);
                if (planned.contains(support) || !canSupport(support) || !player.level().getBlockState(support).canBeReplaced()) continue;
                int before = out.size();
                Set<BlockPos> plannedBefore = new LinkedHashSet<>(planned);
                if (fill(player, support, stack, planned, out, max - 1, depth - 1)) {
                    click = plan(player, pos, stack, planned);
                    if (click != null) break;
                }
                // That support led nowhere: undo it.
                out.subList(before, out.size()).clear();
                planned.retainAll(plannedBefore);
            }
        }
        if (click == null && on(airPlace)) click = air(player, pos, stack);
        if (click == null || out.size() >= max) return false;
        out.add(click);
        planned.add(pos);
        return true;
    }

    private static final Direction[] SUPPORT_ORDER = {
            Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP};

    /**
     * Like BlockPlacer.plan, with StrictDirection and Raytrace, and counting the {@code planned} blocks as already
     * there to click against.
     */
    private BlockPlacer.Placement plan(LocalPlayer player, BlockPos pos, ItemStack stack, Set<BlockPos> planned) {
        if (!(stack.getItem() instanceof BlockItem item)) return null;
        ClientLevel world = MC.level;
        if (!world.getBlockState(pos).canBeReplaced() || planned.contains(pos)) return null;
        if (!unobstructed(player, item, pos)) return null;
        Vec3 eye = player.getEyePosition();
        double reach = player.blockInteractionRange();
        BlockPlacer.Placement best = null;
        double bestDist = Double.MAX_VALUE;
        // Rotating, or on Grim, the server checks the click against the look: only a face the real eye sees.
        boolean mustSee = on(strictDirection) || on(rotate) || AntiCheat.strict() == StrictFaces.Mode.Grim;
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            boolean solid = planned.contains(neighbor) || !world.getBlockState(neighbor).canBeReplaced();
            if (!solid) continue;
            Direction face = dir.getOpposite();
            Vec3 hit = Vec3.atCenterOf(neighbor).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            double dist = eye.distanceTo(hit);
            if (dist > reach || dist >= bestDist) continue;
            if (mustSee && !facesEye(eye, neighbor, face)) continue;
            if (!AntiCheat.faceAllowed(player, neighbor, face)) continue;
            if (on(raytrace) && !planned.contains(neighbor) && !visible(player, eye, hit, neighbor, face)) continue;
            best = new BlockPlacer.Placement(pos.immutable(), neighbor.immutable(), face, hit);
            bestDist = dist;
        }
        return best;
    }

    /** AirPlace: a click on the empty block itself, which the server fills. */
    private BlockPlacer.Placement air(LocalPlayer player, BlockPos pos, ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return null;
        if (!unobstructed(player, item, pos)) return null;
        Vec3 hit = Vec3.atCenterOf(pos);
        if (player.getEyePosition().distanceTo(hit) > player.blockInteractionRange()) return null;
        return new BlockPlacer.Placement(pos.immutable(), pos.immutable(), Direction.UP, hit);
    }

    /** The spot is empty and nothing stands in the way of {@code stack}'s block. */
    protected final boolean placeable(LocalPlayer player, BlockPos pos, ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && MC.level.getBlockState(pos).canBeReplaced() && unobstructed(player, item, pos);
    }

    /** A face next to the spot can be clicked now, with this module's StrictDirection and Raytrace. */
    protected final boolean clickable(LocalPlayer player, BlockPos pos, ItemStack stack) {
        return plan(player, pos, stack, Set.of()) != null;
    }

    /** Level.isUnobstructed, except that a crystal just hit does not count. */
    private boolean unobstructed(LocalPlayer player, BlockItem item, BlockPos pos) {
        ClientLevel world = MC.level;
        BlockState state = item.getBlock().defaultBlockState();
        VoxelShape shape = state.getCollisionShape(world, pos, CollisionContext.placementContext(player));
        if (shape.isEmpty()) return true;
        VoxelShape placed = shape.move(pos);
        long now = System.currentTimeMillis();
        for (Entity entity : world.getEntities((Entity) null, placed.bounds(), entity -> entity.blocksBuilding)) {
            if (entity.isRemoved() || (entity instanceof EndCrystal && hitFresh(hits.get(entity.getId()), now))) continue;
            if (Shapes.joinIsNotEmpty(placed, Shapes.create(entity.getBoundingBox()), BooleanOp.AND)) return false;
        }
        for (Map.Entry<Integer, Incoming> crystal : incoming(now)) {
            if (hitFresh(hits.get(crystal.getKey()), now)) continue;
            if (Shapes.joinIsNotEmpty(placed, Shapes.create(crystal.getValue().box()), BooleanOp.AND)) return false;
        }
        return true;
    }

    /** A crystal spawn received on the network thread, at {@code at} ms. */
    private record Incoming(Vec3 position, long at) {
        AABB box() {
            return crystalBox(position);
        }
    }

    /** A crystal's box: 2 wide and 2 tall, standing on {@code position}. Package-private for the tests. */
    static AABB crystalBox(Vec3 position) {
        return new AABB(position.x - 1.0, position.y, position.z - 1.0, position.x + 1.0, position.y + 2.0, position.z + 1.0);
    }

    /** The incoming crystals still not in the world, the stale ones dropped. Client thread. */
    private List<Map.Entry<Integer, Incoming>> incoming(long now) {
        List<Map.Entry<Integer, Incoming>> out = new ArrayList<>();
        for (Map.Entry<Integer, Incoming> entry : incoming.entrySet()) {
            if (now - entry.getValue().at() > INCOMING_MS || MC.level.getEntity(entry.getKey()) != null) incoming.remove(entry.getKey());
            else out.add(entry);
        }
        return out;
    }

    /** A hit that recent still counts: the crystal is gone on the server and its removal is on the way. */
    static boolean hitFresh(Long hitAt, long now) {
        return hitAt != null && now - hitAt < ATTACK_MS;
    }

    /** A spot is clicked again once a newer hit cleared it, or when the last click has had time to fail. */
    static boolean clickDue(Long clickedAt, long lastHit, long now) {
        return clickedAt == null || lastHit > clickedAt || now - clickedAt >= ATTACK_MS;
    }

    /** The face is turned towards the eye: the eye is on the outside of its plane. */
    protected static boolean facesEye(Vec3 eye, BlockPos neighbor, Direction face) {
        return StrictFaces.visible(eye, neighbor, face);
    }

    private static boolean visible(LocalPlayer player, Vec3 eye, Vec3 hit, BlockPos neighbor, Direction face) {
        BlockHitResult result = player.level().clip(new ClipContext(eye, hit, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return result.getType() == HitResult.Type.MISS || (result.getBlockPos().equals(neighbor) && result.getDirection() == face);
    }

    // ---- Crystals ----

    /** Hits one crystal standing in an empty spot; a new crystal never waits for the last one's hit. */
    private void clearCrystals(LocalPlayer player, List<BlockPos> spots) {
        if (AutoCrystal.needsWeapon(player) || AutoExp.threwThisTick()) return;
        long now = System.currentTimeMillis();
        for (BlockPos pos : spots) {
            if (!player.level().getBlockState(pos).canBeReplaced()) continue;
            for (EndCrystal crystal : player.level().getEntitiesOfClass(EndCrystal.class, new AABB(pos), Entity::isAlive)) {
                if (!hitFresh(hits.get(crystal.getId()), now) && hit(player, crystal.getId(), crystal.getBoundingBox())) return;
            }
        }
        // Not in the world yet, but the server has it: hit it by its ID.
        List<Map.Entry<Integer, Incoming>> pending = incoming(now);
        for (BlockPos pos : spots) {
            if (!player.level().getBlockState(pos).canBeReplaced()) continue;
            AABB spot = new AABB(pos);
            for (Map.Entry<Integer, Incoming> crystal : pending) {
                AABB box = crystal.getValue().box();
                if (box.intersects(spot) && !hitFresh(hits.get(crystal.getKey()), now) && hit(player, crystal.getKey(), box)) return;
            }
        }
    }

    private boolean hit(LocalPlayer player, int id, AABB box) {
        if (!player.isWithinAttackRange(player.getActiveItem(), box, 0.0)) return false;
        if (on(rotate)) {
            float[] face = AutoCrystal.sendable(player, aimAt(player, box.getCenter()));
            AimArbiter.sendNow(face[0], face[1]);
        }
        ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$syncSlot();
        MC.getConnection().send(EntityIds.attackPacket(id));
        Swings.attack(player);
        player.resetAttackStrengthTicker();
        lastAttack = System.currentTimeMillis();
        hits.put(id, lastAttack);
        return true;
    }

    // ---- Packets (network thread: only flags, or work handed to the client thread) ----

    private void onReceive(PacketEvent.Receive event) {
        LocalPlayer player = MC.player;
        if (player == null) return;
        switch (event.packet()) {
            case ClientboundRespawnPacket ignored -> {
                if (on(autoDisable)) disableReason = "you respawned";
            }
            case ClientboundExplodePacket explode -> {
                if (explode.playerKnockback().isPresent()) afterPacket(() -> pushed = true);
                if (placeOnExplosion()) {
                    Vec3 at = explode.center();
                    afterPacket(() -> explodedAt(at));
                }
            }
            case ClientboundSetEntityMotionPacket motion -> {
                if (motion.id() == player.getId()) afterPacket(() -> pushed = true);
            }
            case ClientboundPlayerPositionPacket position -> {
                // A teleport (more than 3 blocks, as Mio): the new spot is the height to judge Jump from.
                boolean teleport = player.position().distanceTo(position.change().position()) > TELEPORT;
                double teleportY = position.change().position().y;
                afterPacket(() -> {
                    pushed = true;
                    if (teleport) groundY = teleportY;
                });
                if (on(autoDisable) && on(rubberBand) && player.position().distanceTo(position.change().position()) >= RUBBERBAND) {
                    disableReason = "the server set you back";
                }
            }
            case ClientboundBlockUpdatePacket update -> {
                if (sequential() && update.getBlockState().canBeReplaced()) {
                    CombatLogger.surroundBreak(update.getPos(), Direction.UP);
                    afterPacket(this::placeNow);
                }
            }
            case ClientboundSectionBlocksUpdatePacket ignored -> {
                if (sequential()) afterPacket(this::placeNow);
            }
            case ClientboundAddEntityPacket spawn -> {
                if (spawn.getType() == EntityTypes.END_CRYSTAL) {
                    Vec3 at = new Vec3(spawn.getX(), spawn.getY(), spawn.getZ());
                    incoming.put(spawn.getId(), new Incoming(at, System.currentTimeMillis()));
                    if (on(attack)) afterPacket(() -> hitSpawned(spawn.getId(), at));
                }
            }
            case ClientboundRemoveEntitiesPacket remove -> {
                for (int id : remove.entityIds()) incoming.remove(id);
            }
            default -> {
            }
        }
    }

    /** Pearl: a use of the hand holding an ender pearl is a throw. */
    private void onSend(PacketEvent.Send event) {
        if (!(event.packet() instanceof ServerboundUseItemPacket use) || !on(autoDisable) || !on(pearl)) return;
        LocalPlayer player = MC.player;
        if (player != null && player.getItemInHand(use.hand()).is(Items.ENDER_PEARL)) disableReason = "you threw a pearl";
    }

    /**
     * Runs {@code task} on the client thread once the packet itself has been handled there: the packet is queued
     * after this event, so the task queues itself once more behind it.
     */
    private static void afterPacket(Runnable task) {
        MC.execute(() -> MC.execute(task));
    }

    /** Places as soon as the packet being handled has taken effect, Delay or not. Network thread. */
    protected final void placeSoon() {
        afterPacket(this::placeNow);
    }

    private boolean live(LocalPlayer player) {
        return isEnabled() && AutoCrystal.canAct(player) && MC.level == level;
    }

    /** Hachimi's PrePlace on explosions: a crystal that blew up frees its spot before its removal arrives. Off here. */
    protected boolean placeOnExplosion() {
        return false;
    }

    /**
     * An explosion at {@code at}: the crystals there are gone on the server, so they count as hit and the spots are
     * filled now, without waiting for the entity's removal or the Delay.
     */
    private void explodedAt(Vec3 at) {
        LocalPlayer player = MC.player;
        if (!live(player) || !active(player)) return;
        long now = System.currentTimeMillis();
        boolean any = false;
        for (Entity entity : MC.level.getEntities((Entity) null, new AABB(at, at).inflate(0.5), e -> e instanceof EndCrystal)) {
            hits.put(entity.getId(), now);
            any = true;
        }
        if (!any) return;
        boolean empty = false;
        for (BlockPos pos : positions(player)) empty |= player.level().getBlockState(pos).canBeReplaced();
        if (empty) place(player);
    }

    /** Sequential: a block changed, so the spots are filled now, delay or not. */
    private void placeNow() {
        LocalPlayer player = MC.player;
        if (!live(player) || !active(player)) return;
        if (!sequentialReady()) return;
        boolean empty = false;
        for (BlockPos pos : positions(player)) empty |= player.level().getBlockState(pos).canBeReplaced();
        if (empty) sequentialDone(place(player));
    }

    /** A crystal just spawned next to a spot: hit it and fill the spot at once. */
    private void hitSpawned(int id, Vec3 at) {
        LocalPlayer player = MC.player;
        if (!live(player) || !active(player)) return;
        if (!(MC.level.getEntity(id) instanceof EndCrystal crystal) || !crystal.isAlive()) return;
        if (AutoCrystal.needsWeapon(player) || AutoExp.threwThisTick()) return;
        BlockPos block = BlockPos.containing(at);
        boolean near = false;
        for (BlockPos pos : positions(player)) near |= pos.closerThan(block, CRYSTAL_NEAR);
        if (near && hit(player, crystal.getId(), crystal.getBoundingBox())) place(player);
    }

    // ---- Helpers for subclasses ----

    /** Obsidian-like: blast resistant, solid, no anvil and nothing that falls. */
    protected static boolean resistant(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return false;
        Block block = item.getBlock();
        if (block instanceof AnvilBlock || block instanceof FallingBlock) return false;
        return block.getExplosionResistance() >= MIN_RESISTANCE
                && !block.defaultBlockState().getCollisionShape(MC.level, BlockPos.ZERO).isEmpty();
    }

    /** Another player, alive, not a friend and not you. */
    protected static boolean enemy(LocalPlayer player, Player other) {
        return other != player && other.isAlive() && !other.isSpectator() && !other.isRemoved()
                && !Manager.FRIEND.contains(other.getGameProfile().name());
    }

    /** Wears at least one piece of armor. */
    protected static boolean armored(Player other) {
        for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
            if (slot.isArmor() && !other.getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }

    protected static float[] aimAt(LocalPlayer player, Vec3 point) {
        Vec3 eye = player.getEyePosition();
        return RotationMath.rotation(eye.x, eye.y, eye.z, point.x, point.y, point.z);
    }

    // ---- Render ----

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
