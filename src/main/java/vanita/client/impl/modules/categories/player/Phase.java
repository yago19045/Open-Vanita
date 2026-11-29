package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.player.LookTracker;
import vanita.client.impl.util.player.PearlPhysics;
import vanita.client.impl.util.player.PhaseMath;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.SpeedMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.world.BlockPlacer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Gets the body into a wall.
 * <p>
 * Pearl: throws an ender pearl whose teleport lands the body half inside a wall. A pearl teleports its thrower to where
 * it was when the tick that hits began, so the aim is a landing point just off the wall at the end of a whole tick of
 * flight (PearlPhysics). One action a tick (a block, a cobweb or the pearl): its aim is set at aiStep so this tick's
 * movement packet carries it, and the action and the restore happen at the end of LocalPlayer.tick
 * (MixinLocalPlayer), before any frame. When no aimed landing works (crawling, already in a wall, an odd shape), it
 * tries every throw on a grid and takes the closest landing that gets the body further into a wall. A throw never lifts
 * the feet: one that hits as it leaves takes you up to your eyes.
 * <p>
 * Clip (Mio's): a position a hair's width into the wall you push against, so the server lets you in; Auto does it
 * whenever you walk into a wall.
 * <p>
 * Corner (polloshook's corner clip): walks into the nearest corner with two walls, then steps into them with position
 * packets, each followed by an out-of-bounds one, and sends no rotations.
 */
@AutoService(Module.class)
public class Phase extends Module {

    public enum Mode { Pearl, Clip, Corner }

    public enum Attack { None, Entities, Blocks, Both }

    public static Phase INSTANCE;

    /** Longer than any flight Phase aims. */
    private static final int TRACE_TICKS = 20;
    /** Entities are hit this far outside their box, as ProjectileUtil does. */
    private static final double ENTITY_MARGIN = 0.3;
    /** How far the simulated landing may be from the aimed one. */
    private static final double LANDING_SLACK = 0.3;
    /** How far the height a throw reaches may be from the aimed landing's. */
    private static final double HEIGHT_TOLERANCE = 0.3;
    /** Nearest traces at most this many landings a tick, closest first. */
    private static final int MAX_CANDIDATES = 8;
    /** One-shot use gives up after this many ticks without throwing. */
    private static final int ONE_SHOT_TICKS = 20;
    private static final long AWAIT_MS = 500;
    /** After a throw, how long the push out of blocks stays off before the body has to be in the wall to keep it. */
    private static final int HOLD_GRACE_TICKS = 40;
    /** A landing may not take the feet further up or down than this. */
    private static final double MAX_RISE = 0.5;
    /** A throw has to get this much more of the body into blocks than it already is. */
    private static final double MIN_GAIN = 0.005;
    /** Search: how far a landing may be, and the grid of throws it tries. */
    private static final double SEARCH_RANGE = 3.0;
    private static final int SEARCH_YAW_STEP = 5;
    private static final float SEARCH_PITCH_MIN = -30f;
    private static final float SEARCH_PITCH_STEP = 1.5f;
    /** Search with Look or without Dynamic: how far off the chosen direction a landing may be. */
    private static final double SEARCH_CONE = 67.5;
    /** Always and SafePriority search at most once in this many ticks. */
    private static final int SEARCH_EVERY = 5;

    private static final int CLIP_DELAY = 10;
    private static final double CLIP_MOVE = 0.6 * 0.1;
    private static final double CLIP_DEPTH = 0.0624;
    private static final double BOUNDS_Y = -87.0;

    public final EnumSetting<Mode> mode = enm("Mode", "Pearl throws a pearl into the wall; Clip nudges you into the wall you face; Corner walks into a corner", Mode.Pearl);
    public final BooleanSetting auto = bool("Auto", "Clip: stays on and clips whenever you walk into a wall", () -> mode.get() == Mode.Clip, false);
    public final NumberSetting clipDelay = num("ClipDelay", "Auto: time between two clips", 0.0, 3.0, 1.0, 0.1, null, null).withSuffix("s").in(auto);
    public enum AimMode { Hachimi, Simulated }

    public final EnumSetting<AimMode> aimMode = enm("Aim",
            "Hachimi throws at once onto your block's floor, towards the closest corner next to a resistant block; Simulated traces the pearl to a landing in the wall",
            this::pearl, AimMode.Hachimi);
    public final NumberSetting pitch = num("Pitch", "Hachimi with Look: how steeply down the pearl goes", () -> pearl() && hachimi() && this.look.get(), 70, 90, 85, 1, null, null).withSuffix("°");
    public final NumberSetting factor = num("Factor", "Hachimi: how far from your block's middle towards the corner the pearl lands", () -> pearl() && hachimi() && !this.look.get(), 0, 0.45, 0.3, 0.05, null, null).withSuffix("b");
    public final EnumSetting<Attack> attack = enm("Attack", "Breaks what is in the pearl's way: frames and the like, instamine blocks", this::simulated, Attack.Both);
    public final BooleanSetting look = bool("Look", "Phases into the side or corner you look at with the mouse, whatever modules do to your rotation", () -> pearl() && (hachimi() || !this.nearest.get()), false);
    public final BooleanSetting dynamic = bool("Dynamic", "Goes for the closest side with a wall instead of the side you stand at", () -> simulated() && !look.get(), true);
    public final BooleanSetting cobweb = bool("CobWeb", "Places a cobweb at your feet first; without one it does not throw", this::pearl, false);
    public final BooleanSetting inventory = bool("Inventory", "Also takes the pearl, the cobweb and the blocks from the main inventory, swapping with Alt", this::pearl, true);
    public final BooleanSetting always = bool("Always", "Stays on and phases whenever you touch a wall", this::pearl, false);
    public final BooleanSetting safe = bool("SafePriority", "Only into obsidian, crying obsidian, netherite and bedrock; stays on until it can", this::simulated, false);
    public final BooleanSetting inBlocks = bool("InBlocks", "Also when already inside a block", this::pearl, false);
    public final BooleanSetting inCrawl = bool("InCrawl", "Also while crawling", this::pearl, false);
    public final BooleanSetting avoid = bool("Avoid", "Does not throw if the pearl would hit someone first", this::simulated, true);
    public final BooleanSetting modern = bool("1.21", "1.21.2+ pearl physics; off for older servers", this::simulated, true);
    public final BooleanSetting nearest = bool("Nearest", "Phases into the nearest wall within Range, touching it or not", this::simulated, false);
    public final NumberSetting range = num("Range", "Nearest: how far to look for a wall", () -> simulated() && nearest.get(), 1, 8, 3, 0.5, null, null).withSuffix("b");
    public final BooleanSetting place = bool("Place", "Places a block to phase into when there is no wall", this::simulated, false);
    public final BooleanSetting await = bool("Await", "Place: waits for the server to confirm the block", () -> simulated() && place.get(), true);
    public final BooleanSetting flatten = bool("Flatten", "Place: fills the floor under the landing when it is missing", () -> simulated() && place.get(), false);

    private enum Kind { FLOOR, WALL, WEB, THROW }

    /** One tick's action: the block to fill, or where the throw lands. */
    private record Step(Kind kind, float yaw, float pitch, BlockPos pos, Vec3 landing) {}

    /** Where the pearl leaves the thrower at the end of the tick it is thrown in, with the aim to land there. */
    private record Aim(Vec3 landing, float yaw, float pitch) {}

    /** A simulated throw: where it lands (null if it never hits), what to break on the way, and whether it hits someone. */
    private record Trace(Vec3 landing, List<Entity> entities, Set<BlockPos> blocks, boolean hitsLiving) {}

    /** The action whose aim is on the player, due at the end of this tick. */
    private Step pending;
    private float savedYaw, savedPitch, savedHeadYaw;
    private int ticksLeft;
    private int searchWait;
    /** Why {@link #next} found nothing to do. */
    private String reason = "";
    /** {@link #next} found the item in the main inventory but a click is not safe yet: wait instead of giving up. */
    private boolean clickWait;
    /** A throw's hold on the push out of blocks; {@link #holdTicks} is the grace while the pearl flies. */
    private boolean holding;
    private int holdTicks;
    /** Place's Await: the block waited for and until when. */
    private BlockPos awaitPos;
    private long awaitDeadline;
    private volatile boolean acked;
    /** The ack is seen on the network thread; the tick after, the client has applied it. */
    private boolean ackSeen;

    private double cornerX, cornerZ;
    private int clipTime;
    private boolean doBounds;
    /** The last position sent to the server. */
    private double serverX, serverY, serverZ;

    public Phase() {
        super("Phase", "Gets you into the wall next to you", Category.PLAYER);
        INSTANCE = this;
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(PacketEvent.Send.class, this::onSend);
    }

    private boolean pearl() {
        return mode.get() == Mode.Pearl;
    }

    private boolean hachimi() {
        return aimMode.get() == AimMode.Hachimi;
    }

    private boolean simulated() {
        return pearl() && !hachimi();
    }

    @Override
    public void onEnable() {
        pending = null;
        awaitPos = null;
        ticksLeft = ONE_SHOT_TICKS;
        searchWait = 0;
        cornerX = 0;
        cornerZ = 0;
        clipTime = 0;
        doBounds = false;
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) {
            disable();
            return;
        }
        serverX = player.getX();
        serverY = player.getY();
        serverZ = player.getZ();
        groundTicks = 0;
        lastClip = 0;
        if (mode.get() == Mode.Clip && !auto.get()) {
            clip(player, player.getYRot());
            disable();
        }
    }

    // ---- Clip ----

    /** Clip's nudge into the wall: far too small to see, enough for the server to count you inside. */
    private static final double NUDGE = 1.0E-8;
    /** Auto: on the ground this many ticks first. */
    private static final int GROUND_TICKS = 5;

    private int groundTicks;
    private long lastClip;

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) return;
        groundTicks = player.onGround() ? groundTicks + 1 : 0;
        if (mode.get() != Mode.Clip || !auto.get()) return;
        if (System.currentTimeMillis() - lastClip < clipDelay.getDouble() * 1000) return;
        Module step = Manager.MODULE.getModuleByName("Step");
        if (step != null && step.isEnabled()) return;
        if (!player.horizontalCollision || groundTicks < GROUND_TICKS) return;
        clip(player, wallYaw(player));
        lastClip = System.currentTimeMillis();
    }

    /** The yaw from the middle of your block to its side you walk into (forward with no keys held). */
    private static float wallYaw(LocalPlayer player) {
        Vec2 input = player.input.getMoveVector();
        double strafe = input.x;
        double forward = input.y;
        if (strafe == 0 && forward == 0) forward = 1;
        double yaw = Math.toRadians(player.getYRot());
        double length = Math.hypot(strafe, forward);
        double mx = (strafe * Math.cos(yaw) - forward * Math.sin(yaw)) / length * 2.0;
        double mz = (forward * Math.cos(yaw) + strafe * Math.sin(yaw)) / length * 2.0;
        BlockPos block = player.blockPosition();
        double px = Mth.clamp(player.getX() + mx, block.getX(), block.getX() + 1.0);
        double pz = Mth.clamp(player.getZ() + mz, block.getZ(), block.getZ() + 1.0);
        double cx = block.getX() + 0.5;
        double cz = block.getZ() + 0.5;
        return Math.round(RotationMath.rotation(cx, 0, cz, px, 0, pz)[0]);
    }

    private static void clip(LocalPlayer player, float yaw) {
        if (MC.getConnection() == null) return;
        double rad = Math.toRadians(yaw);
        double x = player.getX() - Math.sin(rad) * NUDGE;
        double z = player.getZ() + Math.cos(rad) * NUDGE;
        player.setPos(x, player.getY(), z);
        MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, player.getY(), z, true, player.horizontalCollision));
    }

    @Override
    public void onDisable() {
        pending = null;
        awaitPos = null;
    }

    /** aiStep, before this tick's movement packet: picks the action and aims so the packet carries the rotation. */
    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        if (!pearl() || pending != null || player == null || MC.level == null || MC.gameMode == null) return;
        if (!staysOn() && --ticksLeft < 0) {
            giveUp(clickWait ? reason : "no throw stayed on target");
            return;
        }
        if (waiting()) return;
        Step step = next(player);
        if (step == null) {
            // An item in the main inventory waits for a safe click until the one-shot time runs out.
            if (!staysOn() && !clickWait) giveUp(reason);
            return;
        }
        // Only the movement packet carries the aim (AimArbiter): turning the real rotation here, before the move,
        // would walk the held keys towards the aim and off the wall.
        pending = step;
    }

    /** The aim this tick's movement packet carries for the pending action, or null. */
    public static float[] aim() {
        Phase module = INSTANCE;
        if (module == null || !module.isEnabled() || module.pending == null) return null;
        return new float[]{module.pending.yaw(), module.pending.pitch()};
    }

    /** MixinLocalPlayer, end of LocalPlayer.sendChanges: the aimed movement packet is out. */
    public static void afterTick() {
        Phase module = INSTANCE;
        if (module == null) return;
        // Also while off: a one-shot throw turns the module off before the pearl lands.
        if (module.holding) module.updateHold();
        if (!module.isEnabled()) return;
        if (module.mode.get() == Mode.Corner) module.sendBounds();
        else if (module.pending != null) module.act();
    }

    /**
     * MixinLocalPlayer: vanilla pushes the body out of the block it is in, which would undo the phase. From a throw
     * on, that push stays off until the body is out of the wall again.
     */
    public static boolean holdsPhase() {
        Phase module = INSTANCE;
        return module != null && module.holding;
    }

    /** True while a throw's aim is on the player's rotation, so nothing else rewrites the rotation this tick. */
    public static boolean aiming() {
        Phase module = INSTANCE;
        return module != null && module.isEnabled() && module.pending != null;
    }

    /** Past the grace for the pearl to fly and land, the hold ends once the body is out of the wall. */
    private void updateHold() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null) {
            holding = false;
            return;
        }
        if (holdTicks > 0) {
            holdTicks--;
            return;
        }
        if (!overlaps(player.level(), bodyAbove(player.getBoundingBox()))) holding = false;
    }

    // ---- Pearl ----

    /** Keeps trying instead of giving up: Always, or SafePriority until a safe wall turns up. */
    private boolean staysOn() {
        return always.get() || safe.get();
    }

    /** One-shot use found nothing to do: says why and turns off. */
    private void giveUp(String why) {
        ChatUtil.sendInfo("Phase", "Phase: " + why);
        disable();
    }

    /** This tick's action, or null when there is nothing to do ({@link #reason} says why). */
    private Step next(LocalPlayer player) {
        clickWait = false;
        int pearlSlot = BlockPlacer.findItem(player, Phase::isPearl, inventory.get());
        if (pearlSlot == BlockPlacer.NONE) return fail(noPearl(inventory.get()));
        if (player.getCooldowns().isOnCooldown(BlockPlacer.stackAt(player, pearlSlot))) return fail("pearl on cooldown");
        if (!InventorySwap.ready(player, pearlSlot)) return waitClick("pearl in the inventory: stop sneaking to click it");
        if (!inCrawl.get() && player.isVisuallyCrawling()) return fail("crawling (turn on InCrawl)");
        if (!inBlocks.get() && insideBlock(player)) return fail("already inside a block (turn on InBlocks)");
        if (hachimi()) {
            if (always.get() && !player.horizontalCollision && !touchingWall(player)) return fail("not touching a wall");
            if (look.get()) return throwStep(player, new Aim(null, LookTracker.yaw(player), pitch.getFloat()));
            Aim corner = hachimiAim(player);
            return corner == null ? fail("no resistant block at a corner of your block") : throwStep(player, corner);
        }
        if (always.get() && !nearest.get() && !player.horizontalCollision && !touchingWall(player)) return fail("not touching a wall");
        // A pearl that starts inside a block hits it at once, so no simulated throw goes anywhere: throw blind.
        Vec3 launch = launchPoint(player);
        if (overlaps(player.level(), new AABB(launch, launch).inflate(1.0E-3))) return blindThrow(player);

        List<Vec3> landings = landings(player);
        reason = landings.isEmpty() ? (safe.get() ? "no safe wall there" : "no wall there") : "no throw lands in the wall from here";
        for (Vec3 landing : landings) {
            BlockPos floor = BlockPos.containing(landing.x, landing.y - 0.5, landing.z);
            if (place.get() && flatten.get() && MC.level.getBlockState(floor).canBeReplaced()) {
                Step step = placeStep(player, floor, Kind.FLOOR);
                if (step != null || clickWait) return step;
                continue;
            }
            Aim aim = aim(player, landing);
            if (aim != null) return throwStep(player, aim);
        }

        if (searchWait > 0) {
            searchWait--;
        } else {
            searchWait = staysOn() ? SEARCH_EVERY : 0;
            for (Aim aim : search(player)) {
                if (lands(player, trace(player, aim.yaw(), aim.pitch(), player.getDeltaMovement()), aim.landing())) return throwStep(player, aim);
            }
        }

        // Nothing simulated works: tries anyway when crawling, inside a block or against a wall.
        if (player.isVisuallyCrawling() || insideBlock(player) || player.horizontalCollision || touchingWall(player)) return blindThrow(player);

        if (place.get()) {
            int[] out = PhaseMath.offset(chosenSector(player));
            BlockPos wall = player.blockPosition().offset(out[0], 0, out[1]);
            if (MC.level.getBlockState(wall).canBeReplaced()) {
                Step step = placeStep(player, wall, Kind.WALL);
                return step != null || clickWait ? step : fail("no block to place, or nowhere to place it");
            }
        }
        return null;
    }

    /** The throw, or first the cobweb at the feet when CobWeb wants one. */
    private Step throwStep(LocalPlayer player, Aim aim) {
        BlockPos feet = player.blockPosition();
        if (cobweb.get() && !MC.level.getBlockState(feet).is(Blocks.COBWEB)) {
            Step web = placeStep(player, feet, Kind.WEB);
            return web != null || clickWait ? web : fail("no cobweb to place at your feet");
        }
        return new Step(Kind.THROW, aim.yaw(), aim.pitch(), null, aim.landing());
    }

    /**
     * Mio's throw, for inside a block where no simulated throw gets further in: steeply down towards the wall you walk
     * into (or look at, with Look). On a vanilla server it may only lift you; some servers let it through.
     */
    private Step blindThrow(LocalPlayer player) {
        float yaw = look.get() ? LookTracker.yaw(player) : wallYaw(player);
        float pitch = player.getY() - Math.floor(player.getY()) > 0.1 ? 80f : 85f;
        return throwStep(player, new Aim(null, yaw, pitch));
    }

    /**
     * Hachimi's aim: from the eyes down onto the floor of your block, {@link #factor} from its middle towards the
     * closest corner next to a resistant block ({@link PhaseMath#hachimiCorner}). Landing on the floor there puts the
     * body into both walls of the corner; null when no corner has one.
     */
    private Aim hachimiAim(LocalPlayer player) {
        BlockPos block = player.blockPosition();
        double[] corner = PhaseMath.hachimiCorner(block.getX(), block.getZ(), player.getX(), player.getZ(), factor.getDouble(),
                (dx, dz) -> hachimiWall(block.offset(dx, 0, dz)));
        if (corner == null) return null;
        Vec3 eye = player.getEyePosition();
        float[] rotation = RotationMath.rotation(eye.x, eye.y, eye.z, corner[0], block.getY(), corner[1]);
        return new Aim(null, rotation[0], rotation[1]);
    }

    /** Hachimi's resistant blocks: what crystals cannot break, plus the unbreakable ones you collide with (bedrock, barrier). */
    private static boolean hachimiWall(BlockPos pos) {
        BlockState state = MC.level.getBlockState(pos);
        if (state.isAir()) return false;
        if (state.getBlock().defaultDestroyTime() < 0) return !state.getCollisionShape(MC.level, pos).isEmpty();
        return state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN) || state.is(Blocks.ANCIENT_DEBRIS)
                || state.is(Blocks.NETHERITE_BLOCK) || state.is(Blocks.RESPAWN_ANCHOR) || state.is(BlockTags.ANVIL)
                || state.is(Blocks.ENCHANTING_TABLE) || state.is(Blocks.ENDER_CHEST) || state.is(Blocks.BEACON);
    }

    private Step fail(String why) {
        reason = why;
        return null;
    }

    /** Nothing this tick, but no reason to give up: the item is in the main inventory and a click is not safe yet. */
    private Step waitClick(String why) {
        clickWait = true;
        return fail(why);
    }

    /** The message when no pearl is found; with Inventory the main inventory was searched too. */
    static String noPearl(boolean inventory) {
        return "no ender pearl in the hotbar" + (inventory ? ", offhand or inventory" : " or offhand");
    }

    /** Where to land, best first: the sector's edge, or with Nearest the faces of the walls in range. */
    private List<Vec3> landings(LocalPlayer player) {
        Level level = player.level();
        BlockPos feet = player.blockPosition();
        double x = player.getX();
        double z = player.getZ();
        List<Vec3> result = new ArrayList<>();

        if (!nearest.get()) {
            boolean[] walls = new boolean[8];
            for (int s = 0; s < 8; s++) walls[s] = sectorWall(level, feet, s);
            if (look.get() || !dynamic.get()) {
                int sector = chosenSector(player);
                if (walls[sector]) result.add(edgeLanding(player, sector));
                return result;
            }
            // Closest first, so a sector whose landing fails (a wall that is not safe beside it) falls to the next.
            for (int sector; (sector = PhaseMath.dynamicSector(x, z, walls)) >= 0; walls[sector] = false) {
                result.add(edgeLanding(player, sector));
            }
            return result;
        }

        double reach = range.get().doubleValue();
        int r = (int) Math.ceil(reach) + 1;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                BlockPos wall = feet.offset(dx, 0, dz);
                if (!wall(level, wall)) continue;
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    // Only faces towards the player, with room in front of them.
                    if (dir.getStepX() * (x - (wall.getX() + 0.5)) + dir.getStepZ() * (z - (wall.getZ() + 0.5)) <= 0) continue;
                    if (solid(level, wall.relative(dir))) continue;
                    double[] l = PhaseMath.faceLanding(wall.getX(), wall.getY(), wall.getZ(), dir.getStepX(), dir.getStepZ());
                    if (Math.hypot(l[0] - x, l[2] - z) <= reach) result.add(new Vec3(l[0], l[1], l[2]));
                }
            }
        }
        result.sort(Comparator.comparingDouble(l -> Math.hypot(l.x - x, l.z - z)));
        return result.size() > MAX_CANDIDATES ? result.subList(0, MAX_CANDIDATES) : result;
    }

    /**
     * The side or corner picked without Dynamic: the one the mouse looks at with Look (LookTracker, not the player's
     * rotation, which modules turn), otherwise the one the player stands at.
     */
    private int chosenSector(LocalPlayer player) {
        return look.get() && !nearest.get() ? PhaseMath.lookSector(LookTracker.yaw(player)) : PhaseMath.sector(player.getX(), player.getZ());
    }

    /**
     * The sector has a wall to phase into: the block it faces, and for a corner also either side's block, as the body
     * at a corner overlaps both sides too. At feet or head height.
     */
    private boolean sectorWall(Level level, BlockPos feet, int sector) {
        if ((sector & 1) == 0) return wallColumn(level, feet, sector);
        return wallColumn(level, feet, sector) || wallColumn(level, feet, sector - 1) || wallColumn(level, feet, sector + 1);
    }

    private boolean wallColumn(Level level, BlockPos feet, int sector) {
        int[] out = PhaseMath.offset(sector);
        BlockPos pos = feet.offset(out[0], 0, out[1]);
        return wall(level, pos) || wall(level, pos.above());
    }

    /**
     * Every throw on a grid, for when no aimed landing works: the landings that get the body further into a wall,
     * closest first. Blocks only; the caller traces the entities.
     */
    private List<Aim> search(LocalPlayer player) {
        double now = overlapVolume(player.level(), bodyAbove(player.getBoundingBox()));
        Vec3 movement = player.getDeltaMovement();
        float centre = nearest.get() ? Float.NaN
                : look.get() ? LookTracker.yaw(player)
                : !dynamic.get() ? PhaseMath.sectorYaw(chosenSector(player)) : Float.NaN;
        double x = player.getX();
        double z = player.getZ();
        List<Aim> found = new ArrayList<>();
        for (int yaw = 0; yaw < 360; yaw += SEARCH_YAW_STEP) {
            for (float pitch = SEARCH_PITCH_MIN; pitch <= 90f; pitch += SEARCH_PITCH_STEP) {
                Vec3 landing = trace(player, yaw, pitch, movement, true).landing();
                if (landing == null) continue;
                double distance = Math.hypot(landing.x - x, landing.z - z);
                if (distance > SEARCH_RANGE) continue;
                if (!Float.isNaN(centre) && distance > 0.1
                        && Mth.degreesDifferenceAbs(RotationMath.rotation(x, 0, z, landing.x, 0, landing.z)[0], centre) > SEARCH_CONE) continue;
                if (phases(player, landing, now)) found.add(new Aim(landing, yaw, pitch));
            }
        }
        found.sort(Comparator.comparingDouble(a -> Math.hypot(a.landing().x - x, a.landing().z - z)));
        return found.size() > MAX_CANDIDATES ? found.subList(0, MAX_CANDIDATES) : found;
    }

    private static Vec3 edgeLanding(LocalPlayer player, int sector) {
        double[] l = PhaseMath.edgeLanding(player.getX(), player.getY(), player.getZ(), sector);
        return new Vec3(l[0], l[1], l[2]);
    }

    /** A block to phase into: anything solid, or with SafePriority only the blast-proof ones. */
    private boolean wall(Level level, BlockPos pos) {
        return safe.get() ? isSafe(level.getBlockState(pos)) : solid(level, pos);
    }

    private static boolean isSafe(BlockState state) {
        return state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN) || state.is(Blocks.NETHERITE_BLOCK)
                || state.is(Blocks.BEDROCK);
    }

    private static boolean isSafeItem(ItemStack stack) {
        return stack.is(Items.OBSIDIAN) || stack.is(Items.CRYING_OBSIDIAN) || stack.is(Items.NETHERITE_BLOCK);
    }

    /** The throw that lands at {@code landing}, checked against the world; null if none does. */
    private Aim aim(LocalPlayer player, Vec3 landing) {
        Vec3 from = launchPoint(player);
        double distance = Math.hypot(landing.x - from.x, landing.z - from.z);
        float pitch = PearlPhysics.landingPitch(distance, landing.y - from.y, HEIGHT_TOLERANCE, modern.get());
        if (Float.isNaN(pitch)) return null;
        float yaw = RotationMath.rotation(from.x, 0, from.z, landing.x, 0, landing.z)[0];
        Trace trace = trace(player, yaw, pitch, player.getDeltaMovement());
        return lands(player, trace, landing) ? new Aim(landing, yaw, pitch) : null;
    }

    /** The throw lands where aimed, phasing ({@link #phases}), and nobody is in the way. */
    private boolean lands(LocalPlayer player, Trace trace, Vec3 landing) {
        if (trace.landing() == null || (avoid.get() && trace.hitsLiving())) return false;
        if (Math.hypot(trace.landing().x - landing.x, trace.landing().z - landing.z) > LANDING_SLACK) return false;
        return phases(player, trace.landing(), overlapVolume(player.level(), bodyAbove(player.getBoundingBox())));
    }

    /**
     * With the feet at {@code landing}, at about their height now, more of the body is in blocks than {@code now}
     * (with SafePriority, only in safe blocks).
     */
    private boolean phases(LocalPlayer player, Vec3 landing, double now) {
        if (Math.abs(landing.y - player.getY()) > MAX_RISE) return false;
        AABB body = bodyAbove(player.getBoundingBox().move(landing.subtract(player.position())));
        List<BlockState> inside = overlapping(player.level(), body);
        if (inside.isEmpty() || (safe.get() && !inside.stream().allMatch(Phase::isSafe))) return false;
        return overlapVolume(player.level(), body) > now + MIN_GAIN;
    }

    /** The body above its bottom 0.05, so the floor it stands on does not count. */
    private static AABB bodyAbove(AABB box) {
        return new AABB(box.minX, box.minY + 0.05, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    private Step placeStep(LocalPlayer player, BlockPos pos, Kind kind) {
        int slot = BlockPlacer.findItem(player, placing(kind), inventory.get());
        if (slot == BlockPlacer.NONE) return null;
        BlockPlacer.Placement placement = BlockPlacer.plan(player, pos, BlockPlacer.stackAt(player, slot));
        if (placement == null) return null;
        if (!InventorySwap.ready(player, slot)) {
            return waitClick((kind == Kind.WEB ? "cobweb" : "block") + " in the inventory: stop sneaking to click it");
        }
        Vec3 eye = player.getEyePosition();
        Vec3 hit = placement.hit();
        float[] rotation = RotationMath.rotation(eye.x, eye.y, eye.z, hit.x, hit.y, hit.z);
        return new Step(kind, rotation[0], rotation[1], pos, null);
    }

    private Predicate<ItemStack> placing(Kind kind) {
        if (kind == Kind.WEB) return stack -> stack.is(Items.COBWEB);
        if (kind == Kind.WALL && safe.get()) return Phase::isSafeItem;
        return BlockPlacer::isSolidBlock;
    }

    private void act() {
        Step step = pending;
        pending = null;
        LocalPlayer player = MC.player;
        boolean thrown = false;
        if (player != null) {
            // The use packets carry the player's rotation: the aim, for this action only, before any frame.
            savedYaw = player.getYRot();
            savedPitch = player.getXRot();
            savedHeadYaw = player.getYHeadRot();
            player.setYRot(step.yaw());
            player.setXRot(step.pitch());
        }
        try {
            if (player != null && MC.level != null && MC.gameMode != null) {
                if (step.kind() == Kind.THROW) thrown = throwPearl(player, step);
                else placeBlock(player, step);
            }
        } finally {
            restoreAim(player);
            if (thrown && !always.get()) disable();
        }
    }

    private void placeBlock(LocalPlayer player, Step step) {
        int slot = BlockPlacer.findItem(player, placing(step.kind()), inventory.get());
        if (slot == BlockPlacer.NONE) return;
        BlockPlacer.Placement placement = BlockPlacer.plan(player, step.pos(), BlockPlacer.stackAt(player, slot));
        // The click may have stopped being safe since aiStep: the next tick tries again.
        if (placement == null || !InventorySwap.ready(player, slot)) return;
        acked = false;
        ackSeen = false;
        if (InventorySwap.place(player, placement, slot) && place.get() && await.get()) {
            awaitPos = step.pos();
            awaitDeadline = System.currentTimeMillis() + AWAIT_MS;
        }
    }

    /**
     * Throws if the throw, simulated again after this tick's move, still lands where aimed. Clears the way first; the
     * server handles the attacks and the breaks before the use packet.
     */
    private boolean throwPearl(LocalPlayer player, Step step) {
        int slot = BlockPlacer.findItem(player, Phase::isPearl, inventory.get());
        if (slot == BlockPlacer.NONE || player.getCooldowns().isOnCooldown(BlockPlacer.stackAt(player, slot))) return false;
        // The click may have stopped being safe since aiStep: no throw, the next tick tries again.
        if (!InventorySwap.ready(player, slot)) return false;
        // A held swap would refuse the Alt swap for a main inventory pearl: check before clearing the way, so the
        // attacks and breaks never go out without the throw.
        if (InventorySwap.fromInventory(slot) && HotbarSwap.pending()) return false;
        Vec3 moved = player.position().subtract(player.xo, player.yo, player.zo);
        Trace trace = trace(player, step.yaw(), step.pitch(), moved);
        // A blind throw has no landing to check.
        if (step.landing() != null && !lands(player, trace, step.landing())) return false;

        for (Entity entity : trace.entities()) {
            MC.gameMode.attack(player, entity);
            // A frame holding an item drops it on the first hit and breaks on the second.
            if (entity instanceof ItemFrame frame && !frame.getItem().isEmpty()) MC.gameMode.attack(player, entity);
            Swings.attack(player);
        }
        Set<BlockPos> blocks = new LinkedHashSet<>(trace.blocks());
        if (attacksBlocks()) {
            BlockPos feet = player.blockPosition();
            for (BlockPos pos : new BlockPos[]{feet, feet.above()}) {
                BlockState state = MC.level.getBlockState(pos);
                if (state.is(Blocks.SCAFFOLDING) || (!state.canBeReplaced() && instamine(player, state, pos))) blocks.add(pos);
            }
        }
        for (BlockPos pos : blocks) {
            if (MC.gameMode.startDestroyBlock(pos, Direction.UP)) Swings.attack(player);
        }
        if (!use(player, slot)) return false;
        holding = true;
        holdTicks = HOLD_GRACE_TICKS;
        return true;
    }

    /**
     * Uses the item in {@code slot}; the use packet carries the aimed rotation, which the server applies first. A main
     * inventory slot is Alt-swapped into the held slot for the use and back. False when that swap cannot happen now.
     */
    private static boolean use(LocalPlayer player, int slot) {
        if (InventorySwap.fromInventory(slot)) {
            return HotbarSwap.run(InventorySwap.mode(slot, HotbarSwap.SwapMode.None), slot, () -> {
                MC.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                Swings.use(player, InteractionHand.MAIN_HAND);
            });
        }
        InteractionHand hand = slot == BlockPlacer.OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        Inventory inventory = player.getInventory();
        int previous = inventory.getSelectedSlot();
        boolean swap = slot != BlockPlacer.OFFHAND && slot != previous;
        if (swap) inventory.setSelectedSlot(slot);
        try {
            MC.gameMode.useItem(player, hand);
            Swings.use(player, hand);
        } finally {
            if (swap) inventory.setSelectedSlot(previous);
        }
        return true;
    }

    private void restoreAim(LocalPlayer player) {
        if (player == null) return;
        player.setYRot(savedYaw);
        player.setXRot(savedPitch);
        player.setYHeadRot(savedHeadYaw);
    }

    /** Place's Await: true while the placed block is not confirmed yet. A timeout gives up on it. */
    private boolean waiting() {
        if (awaitPos == null) return false;
        if (acked) {
            if (ackSeen && !MC.level.getBlockState(awaitPos).canBeReplaced()) {
                awaitPos = null;
                return false;
            }
            ackSeen = true;
        }
        if (System.currentTimeMillis() < awaitDeadline) return true;
        awaitPos = null;
        if (!staysOn()) giveUp("the server did not confirm the placed block");
        return true;
    }

    private void onReceive(PacketEvent.Receive event) {
        if (awaitPos != null && event.packet() instanceof ClientboundBlockChangedAckPacket) acked = true;
    }

    /**
     * Follows a throw at (yaw, pitch) from the end of the thrower's tick, the thrower's {@code movement} added as the
     * server does, until something stops it.
     */
    private Trace trace(LocalPlayer player, float yaw, float pitch, Vec3 movement) {
        return trace(player, yaw, pitch, movement, false);
    }

    /** {@code light}: blocks only, and gives up once the pearl is past the search's reach. */
    private Trace trace(LocalPlayer player, float yaw, float pitch, Vec3 movement, boolean light) {
        Level level = player.level();
        boolean mine = attacksBlocks();
        boolean clear = attack.get() == Attack.Entities || attack.get() == Attack.Both;
        Vec3 pos = launchPoint(player);
        Vec3 start = pos;
        double[] vel = PearlPhysics.launch(yaw, pitch);
        vel[0] += movement.x;
        vel[1] += player.onGround() ? 0.0 : movement.y;
        vel[2] += movement.z;
        List<Entity> entities = new ArrayList<>();
        Set<BlockPos> blocks = new LinkedHashSet<>();

        for (int i = 0; i < TRACE_TICKS; i++) {
            double[] move = PearlPhysics.step(vel, modern.get());
            Vec3 next = pos.add(move[0], move[1], move[2]);
            BlockHitResult blockHit = clip(player, pos, next, mine, blocks);
            if (light) {
                if (blockHit != null) return new Trace(pos, entities, blocks, false);
                pos = next;
                if (Math.hypot(pos.x - start.x, pos.z - start.z) > SEARCH_RANGE + 1.0 || pos.y < start.y - 4.0) break;
                continue;
            }
            double blockDist = blockHit == null ? Double.POSITIVE_INFINITY : pos.distanceToSqr(blockHit.getLocation());

            List<Entity> hits = new ArrayList<>();
            Vec3 from = pos;
            for (Entity entity : level.getEntities(player, new AABB(pos, next).inflate(ENTITY_MARGIN + 1.0),
                    e -> e.canBeHitByProjectile() && !e.isSpectator() && (avoid.get() || !(e instanceof LivingEntity)))) {
                Optional<Vec3> hit = entity.getBoundingBox().inflate(ENTITY_MARGIN).clip(pos, next);
                if (hit.isPresent() && pos.distanceToSqr(hit.get()) < blockDist) hits.add(entity);
            }
            hits.sort(Comparator.comparingDouble(e -> e.getBoundingBox().inflate(ENTITY_MARGIN).clip(from, next)
                    .map(from::distanceToSqr).orElse(Double.POSITIVE_INFINITY)));
            for (Entity entity : hits) {
                if (entity instanceof LivingEntity) return new Trace(pos, entities, blocks, true);
                if (!clear || entity instanceof EndCrystal) return new Trace(pos, entities, blocks, false);
                if (!entities.contains(entity)) entities.add(entity);
            }

            if (blockHit != null) return new Trace(pos, entities, blocks, false);
            pos = next;
        }
        return new Trace(null, entities, blocks, false);
    }

    /** The first block the pearl hits between the points; instamine ones are passed through and collected when Blocks is on. */
    private static BlockHitResult clip(LocalPlayer player, Vec3 from, Vec3 to, boolean mine, Set<BlockPos> blocks) {
        Level level = player.level();
        return BlockGetter.<BlockHitResult, Object>traverseBlocks(from, to, null, (ignored, pos) -> {
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) return null;
            if (mine && instamine(player, state, pos)) {
                blocks.add(pos.immutable());
                return null;
            }
            return level.clipWithInteractionOverride(from, to, pos, shape, state);
        }, ignored -> null);
    }

    private boolean attacksBlocks() {
        return attack.get() == Attack.Blocks || attack.get() == Attack.Both;
    }

    private static boolean instamine(LocalPlayer player, BlockState state, BlockPos pos) {
        return !state.isAir() && state.getDestroyProgress(player, player.level(), pos) >= 1.0f;
    }

    private static boolean isPearl(ItemStack stack) {
        return stack.is(Items.ENDER_PEARL);
    }

    /** Where a thrown pearl starts. */
    private static Vec3 launchPoint(LocalPlayer player) {
        return new Vec3(player.getX(), player.getEyeY() - 0.1, player.getZ());
    }

    private static boolean solid(Level level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** A block overlaps the bottom 0.1 of the body. */
    private static boolean insideBlock(LocalPlayer player) {
        AABB box = player.getBoundingBox();
        return overlaps(player.level(), new AABB(box.minX, box.minY, box.minZ, box.maxX, box.minY + 0.1, box.maxZ));
    }

    /** A block is flush against the body's side, above the floor. */
    private static boolean touchingWall(LocalPlayer player) {
        AABB box = player.getBoundingBox();
        return overlaps(player.level(), new AABB(box.minX, box.minY + 0.1, box.minZ, box.maxX, box.maxY, box.maxZ).inflate(0.01, 0, 0.01));
    }

    private static boolean overlaps(Level level, AABB box) {
        return !overlapping(level, box).isEmpty();
    }

    /** How much of the box the blocks' collision fills. */
    private static double overlapVolume(Level level, AABB box) {
        double volume = 0;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            for (AABB part : level.getBlockState(pos).getCollisionShape(level, pos).toAabbs()) {
                AABB p = part.move(pos);
                double dx = Math.min(p.maxX, box.maxX) - Math.max(p.minX, box.minX);
                double dy = Math.min(p.maxY, box.maxY) - Math.max(p.minY, box.minY);
                double dz = Math.min(p.maxZ, box.maxZ) - Math.max(p.minZ, box.minZ);
                if (dx > 0 && dy > 0 && dz > 0) volume += dx * dy * dz;
            }
        }
        return volume;
    }

    /** The blocks whose collision overlaps the box. */
    private static List<BlockState> overlapping(Level level, AABB box) {
        VoxelShape body = Shapes.create(box);
        List<BlockState> result = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (!shape.isEmpty() && Shapes.joinIsNotEmpty(body, shape.move(pos), BooleanOp.AND)) result.add(state);
        }
        return result;
    }

    // ---- Corner ----

    /** MixinLocalPlayer, the player's own move: Corner's movement instead. */
    public static Vec3 move(Vec3 movement) {
        Phase module = INSTANCE;
        if (module == null || !module.isEnabled() || module.mode.get() != Mode.Corner) return movement;
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.getConnection() == null) return movement;
        return module.clipMove(player, movement);
    }

    private Vec3 clipMove(LocalPlayer player, Vec3 movement) {
        double x = player.getX() - player.getBlockX();
        double z = player.getZ() - player.getBlockZ();
        if (!findCorner(x, z, new BlockPos(player.getBlockX(), (int) Math.round(player.getY()), player.getBlockZ()))) return movement;
        double targetX = Mth.lerp(cornerX, 0.3, 0.7);
        double targetZ = Mth.lerp(cornerZ, 0.3, 0.7);
        double offX = x - 0.5;
        double offZ = z - 0.5;
        boolean inCorner = Math.abs(offX) >= 0.19999 && Math.signum(offX) == Math.signum(targetX - 0.5)
                && Math.abs(offZ) >= 0.19999 && Math.signum(offZ) == Math.signum(targetZ - 0.5);
        return inCorner ? wallMove(player, movement, targetX, targetZ, x, z) : outMove(player, movement, targetX, targetZ, x, z);
    }

    /** In the corner: every CLIP_DELAY ticks, one small step into both walls. */
    private Vec3 wallMove(LocalPlayer player, Vec3 movement, double targetX, double targetZ, double x, double z) {
        targetX -= Math.signum(0.5 - targetX) * CLIP_DEPTH;
        targetZ -= Math.signum(0.5 - targetZ) * CLIP_DEPTH;
        double dx = targetX - x;
        double dz = targetZ - z;
        double length = Math.hypot(dx, dz);
        double step = Math.min(length, CLIP_MOVE);
        if (step <= 0.001) return new Vec3(0, movement.y, 0);
        if (--clipTime >= 0) return movement;
        clipTime = CLIP_DELAY;
        double newX = player.getBlockX() + x + step * dx / length;
        double newZ = player.getBlockZ() + z + step * dz / length;
        player.setPos(newX, player.getY(), newZ);
        MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(newX, player.getY(), newZ, true, false));
        doBounds = true;
        return new Vec3(0, movement.y, 0);
    }

    /** Walks to the corner at normal speed. */
    private Vec3 outMove(LocalPlayer player, Vec3 movement, double targetX, double targetZ, double x, double z) {
        double dx = targetX - x;
        double dz = targetZ - z;
        double length = Math.hypot(dx, dz);
        if (length < 1.0E-4) return new Vec3(0, movement.y, 0);
        double speed = SpeedMath.potionSpeed(SpeedMath.BASE_SPEED, amplifier(player.getEffect(MobEffects.SPEED)),
                amplifier(player.getEffect(MobEffects.SLOWNESS)));
        double step = Math.min(length, speed);
        return new Vec3(step * dx / length, movement.y, step * dz / length);
    }

    /** The corner of the block with walls on both its sides closest to (x, z); false if there is none. */
    private boolean findCorner(double x, double z, BlockPos pos) {
        boolean minX = !replaceable(pos.west());
        boolean minZ = !replaceable(pos.north());
        boolean maxX = !replaceable(pos.east());
        boolean maxZ = !replaceable(pos.south());
        boolean found = false;
        double best = Double.MAX_VALUE;
        for (int cx = 0; cx <= 1; cx++) {
            for (int cz = 0; cz <= 1; cz++) {
                if (!(cx == 0 ? minX : maxX) || !(cz == 0 ? minZ : maxZ)) continue;
                double dist = Math.hypot(x - cx, z - cz);
                if (dist < best) {
                    best = dist;
                    cornerX = cx;
                    cornerZ = cz;
                    found = true;
                }
            }
        }
        return found;
    }

    private static boolean replaceable(BlockPos pos) {
        return MC.level.getBlockState(pos).canBeReplaced();
    }

    /** After a step into the walls, a position far below the world, about a block to a random side. */
    private void sendBounds() {
        LocalPlayer player = MC.player;
        if (!doBounds || player == null || MC.getConnection() == null) return;
        doBounds = false;
        double angle = Math.random() * Math.PI * 2.0;
        MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(player.getX() + Math.cos(angle), BOUNDS_Y,
                player.getZ() + Math.sin(angle), true, false));
    }

    /** Corner sends no rotations: rotation packets are dropped and full ones sent as position only. */
    private void onSend(PacketEvent.Send event) {
        if (mode.get() != Mode.Corner || !(event.packet() instanceof ServerboundMovePlayerPacket packet)) return;
        if (packet instanceof ServerboundMovePlayerPacket.Rot) {
            event.setCancelled(true);
            return;
        }
        if (packet instanceof ServerboundMovePlayerPacket.PosRot) {
            event.setCancelled(true);
            double x = packet.getX(serverX);
            double y = packet.getY(serverY);
            double z = packet.getZ(serverZ);
            if ((x != serverX || y != serverY || z != serverZ) && MC.getConnection() != null) {
                MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(x, y, z, packet.isOnGround(), packet.horizontalCollision()));
            }
            return;
        }
        if (packet.hasPosition()) {
            serverX = packet.getX(serverX);
            serverY = packet.getY(serverY);
            serverZ = packet.getZ(serverZ);
        }
    }

    private static int amplifier(MobEffectInstance instance) {
        return instance == null ? -1 : instance.getAmplifier();
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
