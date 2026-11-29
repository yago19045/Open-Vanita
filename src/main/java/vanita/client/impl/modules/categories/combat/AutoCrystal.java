package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.event.events.EntityEvent;
import vanita.client.impl.event.events.MineEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.modules.categories.player.Speedmine;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.combat.CrystalDamage;
import vanita.client.impl.util.combat.CrystalMath;
import vanita.client.impl.util.combat.CrystalAwaits;
import vanita.client.impl.util.combat.CrystalRules;
import vanita.client.impl.util.combat.PlaceRate;
import vanita.client.impl.util.combat.CrystalSpots;
import vanita.client.impl.util.combat.EntityIds;
import vanita.client.impl.util.combat.Inhibit;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.HotbarSwap.SwapMode;
import vanita.client.impl.util.player.InventorySwap;
import vanita.client.impl.util.world.BlockPlacer;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.player.Swings;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.render.TargetCircle;
import vanita.client.impl.util.render.WorldToScreen;
import vanita.client.mixin.LocalPlayerAccessor;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Places and breaks end crystals on the best spot. The spots and the aim are picked at aiStep HEAD, after Speedmine's
 * break and before the move (MoveFix moves with the aim), so the movement packet carries the aim (AimArbiter); the hit, the place and the
 * predicted hits go at the end of LocalPlayer.tick. Instant hits a crystal the moment it spawns. Grim acts at the next
 * tick HEAD instead, Instant included, checked against the last-sent position and rotation, as Grim's Post check flags
 * actions sent after the movement packet.
 */
@AutoService(Module.class)
public class AutoCrystal extends Module {
    public static AutoCrystal INSTANCE;

    /** Inhibit's window, and how long a hit crystal counts as leaving: the ping plus this. */
    private static final long INHIBIT_MARGIN_MS = 50L;
    /** AntiKick: after a hit that may drop items, nothing is predicted for the ping plus this. */
    private static final long DROPS_MARGIN_MS = 100L;
    /** AntiKick: items, orbs, bottles and arrows this close stop the prediction. */
    private static final double RISKY_RANGE = 8.0;
    /** The box stays fully drawn this long after the spot was last placed, then fades over Fade. */
    private static final long RENDER_HOLD_MS = 100L;
    /** Slide: how long the box takes to move to a new spot. */
    private static final long SLIDE_MS = 100L;
    /** Terrain: Mio's damage counts every block under this explosion resistance as air. */
    private static final float TERRAIN_RESISTANCE = 600f;
    /** Grim: a placed crystal is awaited for the ping plus this. */
    private static final long AWAIT_MARGIN_MS = 100L;
    /** Deflector: past the ping, how long a push or a placed crystal is waited on. */
    private static final long DEFLECT_MARGIN_MS = 250L;
    private static final long AFTER_HIT_MS = 150L;

    public enum Rotate { None, Normal, Packet }
    public enum RenderMode { None, Fill, Outline, Both }

    public final EnumSetting<Rotate> rotate = enm("Rotate", "MovementSync off: None never aims, Normal aims in the movement packet, Packet sends a rotation before each action", () -> !AntiCheat.movementSync(), Rotate.Normal);
    public final EnumSetting<SwapMode> swap = enm("Swap", "Puts crystals in hand; crystals in the offhand are used first", SwapMode.Silent);
    public final BooleanSetting inventory = bool("Inventory", "When the hotbar has none, takes crystals, obsidian and the AntiWeakness weapon from the main inventory, swapping with Alt (on Grim not while sneaking)", true);
    public final BooleanSetting pauseOnHold = bool("PauseOnHold", "Pauses swapping while holding food, weapons, or right-clicking", true);
    public final NumberSetting swapDelay = num("SwapDelay", "Swap Normal: ticks after any slot change before it swaps to crystals", () -> this.swap.get() == SwapMode.Normal, 0, 10, 0, 0.5, null, null);
    public final NumberSetting swapPenalty = num("SwapPenalty", "Swap Normal: ticks after any slot change with no place or hit", () -> this.swap.get() == SwapMode.Normal, 0, 10, 0, 0.5, null, null);
    public final NumberSetting enemyRange = num("EnemyRange", "How far enemies are considered", 0, 16, 10, 0.5, null, null).withSuffix("b");
    public final BooleanSetting whileEating = bool("WhileEating", "Places and hits while you use an item; swaps for the crystals go while you eat too, and MultiTask restarts the eat", true);
    public final BooleanSetting instantEat = bool("InstantEat", "Instantly halts crystal operations to consume food/gaps when held", true);

    public final BooleanSetting place = bool("Place", "Places crystals", true);
    public final BooleanSetting basePlace = bool("BasePlace", "With no obsidian spot good enough, places the obsidian for the best one; the crystal follows", false);
    public final BooleanSetting basePlaceAir = bool("Air", "Places obsidian base in the air without needing a support block", false).in(basePlace);
    public final NumberSetting basePlaceDelay = num("Delay", "Least time between two bases; a crystal hit starts it again", 0, 1000, 500, 50, null, null).withSuffix("ms").in(basePlace);
    public final NumberSetting placeDelay = num("PlaceDelay", "Milliseconds between places; 0 places every tick", 0, 1000, 0, 10, null, null).withSuffix("ms").in(place);
    public final BooleanSetting steady = bool("Steady", "MovementSync off: clicks the best spot every tick, a crystal on it or not, without waiting on earlier clicks or skipping refused spots; the server drops a click on a taken spot", () -> !AntiCheat.movementSync(), false).in(place);
    public final NumberSetting placeLimit = num("PlaceLimit", "Most crystal places in any second, spaced evenly; set it to what the server takes (play-scn: 4) so none is refused", 0, 20, 0, 1, "Off", null).in(place);
    public final NumberSetting placeRange = num("PlaceRange", "Reach to the centre of the base block", 0, 6, 4.5, 0.1, null, null).withSuffix("b").in(place);
    public final NumberSetting placeWallRange = num("PlaceWallRange", "MovementSync off: reach to the centre of a base behind blocks", () -> !AntiCheat.movementSync(), 0, 6, 3, 0.1, null, null).withSuffix("b").in(place);

    public final BooleanSetting breakCrystals = bool("Break", "Hits crystals", true);
    public final NumberSetting breakDelay = num("BreakDelay", "Milliseconds between hits; 0 hits every tick", 0, 1000, 0, 10, null, null).withSuffix("ms").in(breakCrystals);
    public final NumberSetting ticksExisted = num("TicksExisted", "Ticks a crystal must have lived before a hit; Instant does not wait", 0, 20, 0, 1, null, null).in(breakCrystals);
    public final NumberSetting breakRange = num("BreakRange", "Reach to the crystal", 0, 6, 4.5, 0.1, null, null).withSuffix("b").in(breakCrystals);
    public final NumberSetting breakWallRange = num("BreakWallRange", "MovementSync off: reach to a crystal behind blocks", () -> !AntiCheat.movementSync(), 0, 6, 3, 0.1, null, null).withSuffix("b").in(breakCrystals);
    public final BooleanSetting instant = bool("Instant", "Hits a crystal the moment it spawns", true).in(breakCrystals);
    public final BooleanSetting sequential = bool("Sequential", "When Instant hits a crystal, places the next one right away instead of on the next tick", true).in(breakCrystals);
    public final BooleanSetting inhibit = bool("Inhibit", "Waits ping + 50 ms before hitting the same crystal again; gives up after 3 hits", true).in(breakCrystals);
    public final EnumSetting<SwapMode> antiWeakness = enm("AntiWeakness", "With Weakness, swaps to a weapon for the hit", SwapMode.Silent).in(breakCrystals);

    public final GroupSetting damageGroup = group("Damage");
    public final NumberSetting minDamage = num("MinDamage", "Least damage to the target", 0, 36, 6, 0.5, null, null).in(damageGroup);
    public final NumberSetting maxSelf = num("MaxSelf", "Most damage to you", 0, 36, 8, 0.5, null, null).in(damageGroup);
    public final NumberSetting damageRatio = num("DamageRatio", "A place must deal the target this many times what it deals you", 0, 5, 1.1, 0.1, "Off", null).in(damageGroup);
    public final NumberSetting minBreak = num("MinBreakDamage", "Least damage to the target for a hit", 0, 36, 5, 0.5, null, null).in(damageGroup);
    public final NumberSetting maxSelfBreak = num("MaxSelfBreak", "Most damage to you from a hit", 0, 36, 20, 0.5, null, null).in(damageGroup);
    public final BooleanSetting antiSuicide = bool("AntiSuicide", "Never places or hits a crystal that would kill you, and never hits one that hurts you more than the target unless it kills", true).in(damageGroup);
    public final NumberSetting crystalRange = num("CrystalRange", "Spots further than this from the target count only when lethal", 0, 16, 12, 0.5, null, null).withSuffix("b").in(damageGroup);
    public final NumberSetting lethal = num("Lethal", "A spot that kills the target in this many crystals ignores MinDamage; 0 turns it off", 0, 5, 1, 0.1, "Off", null).in(damageGroup);
    public final BooleanSetting terrain = bool("Terrain", "Counts blocks under 600 explosion resistance as air for the damage", true).in(damageGroup);
    public final NumberSetting extrapolation = num("Extrapolation", "Ticks ahead the target's position is predicted", 0, 10, 2, 1, null, null).in(damageGroup);

    public final BooleanSetting facePlace = bool("FacePlace", "Places crystals for as little as 0.6 damage once the target is low, its armor wears out or it holds up a shield", false);
    public final NumberSetting faceHealth = num("Health", "Faceplaces a target at this health + absorption or less", 0, 36, 4, 0.5, null, null).withSuffix("hp").in(facePlace);
    public final NumberSetting armorThreshold = num("ArmorThreshold", "Faceplaces when an armor piece of the target is at this durability or less", 0, 100, 10, 1, null, null).withSuffix("%").in(facePlace);
    public final BooleanSetting shieldBreaker = bool("ShieldBreaker", "Faceplaces a target holding up a shield", false).in(facePlace);
    public final BooleanSetting damageSync = bool("DamageSync", "No faceplace while KillAura has a target in reach; crystals under MinDamage go once every 500 ms on a fresh target, faster as its health and armor drop", false).in(facePlace);

    public final BooleanSetting predict = bool("Predict", "Hits the next entity IDs right after placing, before the crystal spawns", false);
    public final NumberSetting predictions = num("Predictions", "How many IDs to predict", 1, 5, 1, 1, null, null).in(predict);
    public final BooleanSetting antiKick = bool("AntiKick", "Skips predicting when an item, XP orb, XP bottle or arrow is near you, or the crystal kills a target without a totem", true).in(predict);

    public final BooleanSetting deflector = bool("Deflector", "MovementSync off: when an enemy shoots an arrow that would come back on themselves (a tipped arrow up), explodes a crystal by it so the blast pushes it off them", () -> !AntiCheat.movementSync(), false);

    private static boolean grimOn() { return AntiCheat.movementSync(); }
    public final BooleanSetting grimOffhandPlace = bool("OffhandPlace", "Places through the offhand swap; once the server's click limit is spent, through the hotbar", AutoCrystal::grimOn, true).in(place);
    public final BooleanSetting grimSelfDefense = bool("SelfDefense", "Also hits an enemy crystal near you that does not kill you, past GrimMaxSelf: the enemy explodes it anyway, at the worst moment", AutoCrystal::grimOn, true).in(breakCrystals);
    public final NumberSetting grimMinDamage = num("GrimMinDamage", "Least damage to a target", AutoCrystal::grimOn, 0, 36, 4, 0.5, null, null).in(damageGroup);
    public final NumberSetting grimMaxSelf = num("GrimMaxSelf", "Most damage to you", AutoCrystal::grimOn, 0, 36, 4, 0.5, null, null).in(damageGroup);
    public final BooleanSetting grimAssumeResistance = bool("AssumeResistance", "Reads Resistance from the particles of a target", AutoCrystal::grimOn, true);
    public final NumberSetting grimAssumedLevel = num("AssumedResistanceLevel", "Level assumed from the particles", AutoCrystal::grimOn, 1, 5, 3, 1, null, null).in(grimAssumeResistance);
    public final NumberSetting grimResistanceHold = num("ResistanceHoldMs", "Keeps the assumption this long", AutoCrystal::grimOn, 0, 5000, 600, 50, null, null).withSuffix("ms").in(grimAssumeResistance);
    public final BooleanSetting grimTurtleDetect = bool("TurtleDetect", "Slows places against a target with Resistance", AutoCrystal::grimOn, true);
    public final NumberSetting grimTurtleCps = num("TurtleCPS", "Places per second against it", AutoCrystal::grimOn, 0.5, 20, 3, 0.5, null, null).in(grimTurtleDetect);
    public final BooleanSetting grimAntiChinese = bool("AntiChinese", "Hits and places next to pistons and redstone blocks near you", AutoCrystal::grimOn, false);
    public final NumberSetting grimAntiChineseRange = num("AntiChineseRange", "Reach to those blocks", AutoCrystal::grimOn, 1, 5.14, 5, 0.1, null, null).withSuffix("b").in(grimAntiChinese);
    public final NumberSetting grimAntiChineseEnemyRange = num("AntiChineseEnemyRange", "Only with an enemy this close", AutoCrystal::grimOn, 1, 30, 8, 0.5, null, null).withSuffix("b").in(grimAntiChinese);
    private final GrimCrystal grim = new GrimCrystal(this);

    public final GroupSetting mineGroup = group("Speedmine");
    public final BooleanSetting grimAntiSurround = bool("AntiSurround", "Counts blocks Speedmine is breaking as air", AutoCrystal::grimOn, true).in(mineGroup);
    public final NumberSetting grimAntiSurroundCompletion = num("AntiSurroundCompletion", "Share of the break that counts", AutoCrystal::grimOn, 0, 100, 70, 1, null, null).withSuffix("%").in(grimAntiSurround);
    public final BooleanSetting mineIgnore = bool("MineIgnore", "Counts a block Speedmine is about to break as air, so a crystal waits beside it", true).in(mineGroup);
    public final BooleanSetting minePlace = bool("MinePlace", "When Speedmine's block breaks, hits the waiting crystal and places one in the hole in the same tick", true).in(mineGroup);
    public final BooleanSetting antiSurround = bool("AntiSurround", "Places crystals beside the surround block Speedmine is breaking before it breaks", true).in(mineGroup);
    public final NumberSetting antiSurroundCompletion = num("AntiSurroundCompletion", "Break progress before AntiSurround places beside the block", 0, 100, 70, 1).withSuffix("%").in(mineGroup);

    public final BooleanSetting render = bool("Render", "Draw AutoCrystal visuals", true);
    public final EnumSetting<RenderMode> renderMode = enm("Mode", "Draws the place spot", RenderMode.Both).in(render);
    public final ColorSetting fill = color("Fill", "Fill colour", new Color(167, 123, 234, 60), true).in(render);
    public final ColorSetting outline = color("Outline", "Outline colour", new Color(167, 123, 234, 255), true).in(render);
    public final NumberSetting lineWidth = num("LineWidth", "Outline width", 0.5, 5, 1.5, 0.1, null, null).in(render);
    public final NumberSetting fade = num("Fade", "The box fades out after the last place", 0, 1000, 300, 10, null, null).withSuffix("ms").in(render);
    public final BooleanSetting slide = bool("Slide", "The box slides to a new spot", true).in(render);
    public final BooleanSetting showDamage = bool("Damage", "Shows the target damage over the box", true).in(render);
    public final BooleanSetting targetCircle = bool("TargetCircle", "A ring gliding up and down the target", false).in(render);
    public final TargetCircle circle = new TargetCircle(this::register, render, targetCircle::get);

    /** An enemy, with its box moved Extrapolation ticks ahead. {@code health} counts absorption. */
    private record Target(Player player, AABB box, float health, float armorPercent) {}

    /**
     * The target a crystal hurts most. {@code face}: DamageSync paces it. {@code kills}: it kills some target that holds
     * no totem.
     */
    private record Score(Target target, float damage, boolean face, boolean kills) {}

    /** Where the crystals are: a hand as it is (slot -1), or an inventory slot Swap puts in the main hand. */
    private record Source(InteractionHand hand, int slot) {}

    /** SwapDelay and SwapPenalty count from these. */
    private long swapDelayFromMs;
    private long swapPenaltyFromMs;
    /** BasePlace: Delay counts from this (a base placed or a crystal hit); the last base placed waits for its crystal. */
    private long baseTimerMs;
    private BlockPos lastForcedBase;

    private record BreakPick(EndCrystal crystal, float[] aim, boolean kills) {}

    private record PlacePick(BlockPos base, CrystalSpots.Placement placement, Target target, float damage,
                             boolean face, boolean kills, Source source, BlockPlacer.Placement basePlan, int obbySlot) {
        PlacePick(BlockPos base, CrystalSpots.Placement placement, Target target, float damage, boolean face, boolean kills, Source source) {
            this(base, placement, target, damage, face, kills, source, null, -1);
        }
    }

    /** Grim: the eye and the {yaw, pitch} the server has, from the last position and rotation sendPosition sent. */
    record Sent(Vec3 eye, float[] aim) {}

    /** The level and player the state belongs to; another one starts over. */
    private ClientLevel level;
    private LocalPlayer levelPlayer;
    private final EntityIds ids = new EntityIds();
    private final Inhibit inhibitor = new Inhibit();
    /** MinePlace: blocks Speedmine broke this tick; the server already has them as air. */
    private final Set<BlockPos> gone = new HashSet<>();
    /** PlaceDelay and BreakDelay count from these: the last place, the last hit (CrystalRules.elapsed). */
    private long lastPlaceMs;
    /** PlaceLimit's record of the places, shared with the Grim path. */
    final PlaceRate placeRate = new PlaceRate();
    private long lastBreakMs;
    /** AntiKick: nothing is predicted until then, as a hit of ours may have dropped items that take the next IDs. */
    private long dropsUntilMs;
    /** The last place spot, which a new one must beat (CrystalRules.beatsHeld). */
    private BlockPos heldBase;
    /** The base of the crystal hit last and when: a click on it just after fails whichever way it is sent. */
    private BlockPos hitBase;
    private long hitBaseMs;
    /** The player the hits are judged on: the last place spot's target. Mio hits nothing without one. */
    private Player focus;
    /** This tick's picks, from beforeMove to afterTick. */
    private BreakPick breakPick;
    private PlacePick placePick;
    /** Grim: last tick's picks, from afterTick to the next beforeTick. */
    private BreakPick pendingBreak;
    private PlacePick pendingPlace;
    /** Grim: crystals spawned since the last beforeTick, for Instant. */
    private final List<EndCrystal> pendingInstant = new ArrayList<>();
    /**
     * Every base clicked whose crystal has not appeared yet (its room and the bases next to it are taken until the ping
     * plus a margin passes), and the bases the server just refused, skipped for a moment.
     */
    private final CrystalAwaits awaits = new CrystalAwaits();
    /** Grim: the base just clicked, and until when its crystal is awaited. */
    private BlockPos awaitedBase;
    private long awaitedUntilMs;
    /** The drawn spot, where the box slides from, when it moved there, when it was last placed, and its damage. */
    private BlockPos shownPos;
    private AABB shownFrom;
    private long shownSince;
    private long shownUntil;
    private float shownDamage;
    /** The place spot's target, for the target circle. */
    private Player shownTarget;
    /** Ticks in a row with a target and no place spot. */
    private int missedTicks;
    /** Deflector: the base placed on to push an arrow, hit the moment its crystal spawns, until then. */
    private BlockPos deflectBase;
    private long deflectUntilMs;
    /** Deflector: arrows already pushed, left alone until then, while the push reaches the client. */
    private final Map<Integer, Long> deflected = new HashMap<>();

    public AutoCrystal() {
        super("AutoCrystal", "Places and breaks end crystals on the best spot", Category.COMBAT);
        INSTANCE = this;
        reset();
        listen(EntityEvent.Spawn.class, this::onSpawn);
        listen(MineEvent.Broken.class, this::onBroken);
        listen(PacketEvent.Send.class, this::onSend);
        listen(PacketEvent.Send.class, event -> grim.onSent(event.packet()));
        listen(PacketEvent.Receive.class, event -> {
            if (AntiCheat.movementSync()) grim.onReceive(event.packet());
        });
    }

    @Override
    public void onEnable() {
        reset();
        level = null;
        levelPlayer = null;
    }

    @Override
    public void onDisable() {
        reset();
        level = null;
        levelPlayer = null;
    }

    /** MaceSpoof: a crystal spot is picked, so the hit is the AutoCrystal's. */
    public static boolean hasPlace() {
        AutoCrystal module = INSTANCE;
        if (module == null || !module.isEnabled()) return false;
        return AntiCheat.movementSync() ? module.grim.hasPendingPlacement() : module.placePick != null;
    }

    /** MixinLocalPlayer, aiStep HEAD after UpdateEvent: Speedmine's break is out and you have not moved yet. */
    public static void beforeMove() {
        AutoCrystal module = INSTANCE;
        if (module == null || !module.isEnabled() || AntiCheat.movementSync()) return;
        module.calculate();
    }

    /** Sync: ticks in a row the AutoCrystal had a target and found no place spot; 0 while it is off. */
    public static int missedTicks() {
        AutoCrystal module = INSTANCE;
        return module == null || !module.isEnabled() ? 0 : module.missedTicks;
    }

    // ---- The calculation ----

    private void calculate() {
        breakPick = null;
        placePick = null;
        LocalPlayer player = MC.player;
        if (!canAct(player)) {
            missedTicks = 0;
            return;
        }
        followLevel();
        long now = System.currentTimeMillis();
        int latency = latency(player);
        long window = latency + INHIBIT_MARGIN_MS;
        inhibitor.retain(this::alive, now, window);
        if (!whileEating.get() && player.isUsingItem()) {
            missedTicks = 0;
            return;
        }

        List<Target> targets = targets(player);
        if (targets.isEmpty()) {
            missedTicks = 0;
            return;
        }
        // Sight and bases see the blocks the server already has as air; the damage may also skip Terrain's weak
        // blocks, and the place damage the blocks Speedmine breaks within the ping.
        CrystalDamage.View sight = new CrystalDamage.View(MC.level, sightIgnored(), false);
        CrystalDamage.View breakWorld = new CrystalDamage.View(MC.level, gone, terrain.get(), TERRAIN_RESISTANCE);
        CrystalDamage.View placeWorld = new CrystalDamage.View(MC.level, placeIgnored(latency), terrain.get(), TERRAIN_RESISTANCE);

        if (breakCrystals.get() && CrystalRules.elapsed(now, lastBreakMs, breakDelay.getDouble())) {
            breakPick = pickBreak(player, targets, breakWorld, sight, now, window);
        }
        Source source = place.get() ? source(player) : null;
        if (source != null) {
            placePick = pickPlace(player, targets, placeWorld, sight, source);
            heldBase = placePick == null ? null : placePick.base();
            if (placePick != null) focus = placePick.target().player();
        }
        missedTicks = placePick == null ? missedTicks + 1 : 0;
        boolean face = placePick != null && placePick.face();
        double wait = face ? 1000.0 / syncSpeed(placePick.target()) : placeDelay.getDouble();
        if (placePick != null && !CrystalRules.elapsed(now, lastPlaceMs, wait)) placePick = null;
        if (deflector.get()) deflect(player, targets, sight, breakWorld, now, window, latency);
        aim(player, sight);
    }

    // ---- Deflector ----

    /**
     * An arrow an enemy shot that will come down on them (a tipped arrow shot up, for its effect): the first crystal
     * whose blast makes it miss, after the ping, goes now, in place of this tick's picks. A crystal standing is hit;
     * otherwise one is placed and hit as it spawns. Your own damage stays within MaxSelf, and AntiSuicide holds.
     */
    private void deflect(LocalPlayer player, List<Target> targets, BlockGetter sight, BlockGetter world, long now,
                         long window, int latency) {
        deflected.values().removeIf(until -> until < now);
        if (deflectBase != null && now > deflectUntilMs) deflectBase = null;
        int delay = latency / 50 + 1;
        for (Target target : targets) {
            Player owner = target.player();
            AABB box = owner.getBoundingBox();
            AABB search = box.inflate(ArrowDeflect.BLAST_REACH, 96.0, ArrowDeflect.BLAST_REACH);
            for (AbstractArrow arrow : MC.level.getEntitiesOfClass(AbstractArrow.class, search,
                    arrow -> arrow.isAlive() && arrow.getOwner() == owner && !deflected.containsKey(arrow.getId()))) {
                Vec3 motion = arrow.getDeltaMovement();
                // Stuck in a block: it flies no more.
                if (motion.lengthSqr() < 1.0e-6 || !MC.level.noCollision(arrow, arrow.getBoundingBox().deflate(1.0e-4))) continue;
                ArrowDeflect.Flight flight = new ArrowDeflect.Flight(arrow.position(), motion);
                if (ArrowDeflect.ticksToHit(flight, box) < delay) continue;
                if (deflectWith(player, target, flight, box, sight, world, now, window, delay, latency)) {
                    deflected.put(arrow.getId(), now + latency + DEFLECT_MARGIN_MS);
                    return;
                }
            }
        }
    }

    private boolean deflectWith(LocalPlayer player, Target target, ArrowDeflect.Flight flight, AABB box, BlockGetter sight,
                                BlockGetter world, long now, long window, int delay, int latency) {
        if (breakCrystals.get()) {
            AABB reach = player.getBoundingBox().inflate(breakRange.getDouble());
            for (EndCrystal crystal : MC.level.getEntitiesOfClass(EndCrystal.class, reach, Entity::isAlive)) {
                if (inhibit.get() && !inhibitor.allows(crystal.getId(), now, window)) continue;
                if (!ArrowDeflect.deflects(flight, box, crystal.position(), delay)) continue;
                float[] aim = breakAim(player, crystal);
                if (!canHit(player, crystal.getBoundingBox(), aim, sight)) continue;
                if (!safeBlast(player, player.getBoundingBox(), crystal.position(), world, maxSelfBreak.getFloat())) continue;
                breakPick = new BreakPick(crystal, aim, false);
                return true;
            }
        }
        Source source = place.get() ? source(player) : null;
        if (source == null) return false;
        double range = Math.min(placeRange.getDouble(), player.blockInteractionRange() + 1.0);
        double reach = breakRange.getDouble();
        List<AABB> ahead = ahead(player);
        AABB selfBox = extrapolated(player);
        awaits.expire(now);
        for (BlockPos base : CrystalSpots.scan(player.position(), player.getEyePosition(), range)) {
            if (awaits.refused(base, now) || !crystalRoomOpen(base)
                    || !CrystalSpots.fits(player, sight, base, reach, ahead)) continue;
            Vec3 center = CrystalSpots.crystalCenter(base);
            // The crystal has to spawn first: a tick more than a hit.
            if (!ArrowDeflect.deflects(flight, box, center, delay + 1)) continue;
            if (!safeBlast(player, selfBox, center, world, maxSelf.getFloat())) continue;
            CrystalSpots.Placement placement = CrystalSpots.placement(player, sight, base, false, placeWallRange.getDouble());
            if (placement == null) continue;
            placePick = new PlacePick(base, placement, target, 0f, false, false, source);
            deflectBase = base;
            deflectUntilMs = now + latency + DEFLECT_MARGIN_MS;
            return true;
        }
        return false;
    }

    /** Your damage from a blast at {@code center} is at most {@code most}, and with AntiSuicide it leaves you alive. */
    private boolean safeBlast(LocalPlayer player, AABB box, Vec3 center, BlockGetter world, float most) {
        float self = selfDamage(player, box, center, world);
        return self <= most && (!antiSuicide.get() || self < health(player));
    }

    /** Deflector: the crystal placed to push an arrow is hit as it spawns, whatever it deals the target. */
    private boolean deflectSpawn(EndCrystal crystal) {
        if (deflectBase == null) return false;
        BlockPos base = BlockPos.containing(crystal.position()).below();
        if (!base.equals(deflectBase)) return false;
        deflectBase = null;
        LocalPlayer player = MC.player;
        long now = System.currentTimeMillis();
        if (!canAct(player) || now > deflectUntilMs || !breakCrystals.get()) return true;
        float[] aim = breakAim(player, crystal);
        if (!canHit(player, crystal.getBoundingBox(), aim, new CrystalDamage.View(MC.level, sightIgnored(), false))) return true;
        if (attack(player, new int[]{crystal.getId()}, aim, now)) noteHit(crystal, now);
        return true;
    }

    /** The crystal in reach whose explosion hurts the focus most and is safe for you (Mio's doBreak); null for none. */
    private BreakPick pickBreak(LocalPlayer player, List<Target> targets, BlockGetter world, BlockGetter sight,
                                long now, long window) {
        List<Target> focused = focused(targets);
        if (focused.isEmpty()) return null;
        AABB search = player.getBoundingBox().inflate(breakRange.getDouble());
        BreakPick best = null;
        float bestDamage = 0f;
        for (EndCrystal crystal : MC.level.getEntitiesOfClass(EndCrystal.class, search, Entity::isAlive)) {
            if (crystal.tickCount < ticksExisted.getInt()) continue;
            if (inhibit.get() && !inhibitor.allows(crystal.getId(), now, window)) continue;
            float[] aim = breakAim(player, crystal);
            if (!canHit(player, crystal.getBoundingBox(), aim, sight)) continue;
            Score score = score(focused, crystal.position(), world, minBreak.getFloat(), Double.MAX_VALUE);
            if (score == null) continue;
            float self = selfDamage(player, player.getBoundingBox(), crystal.position(), world);
            if (refusedHit(player, score, self)) continue;
            if (best == null || score.damage() > bestDamage) {
                best = new BreakPick(crystal, aim, score.kills());
                bestDamage = score.damage();
            }
        }
        return best;
    }

    /**
     * Mio's doPlace: of the bases in the scan's order, the one that hurts a target most and is not refused; a later one
     * wins a tie, and the last spot holds until something beats it. Null for none.
     */
    private PlacePick pickPlace(LocalPlayer player, List<Target> targets, BlockGetter world, BlockGetter sight, Source source) {
        double range = Math.min(placeRange.getDouble(), player.blockInteractionRange() + (AntiCheat.movementSync() ? 0.0 : 1.0));
        double reach = breakRange.getDouble();
        List<AABB> ahead = ahead(player);
        float minimum = minDamage.getFloat();
        double spotRange = crystalRange.getDouble();
        long now = System.currentTimeMillis();
        awaits.expire(now);
        Float held = null;
        if (heldBase != null && !refusedSpot(heldBase, now) && crystalRoomOpen(heldBase)
                && CrystalSpots.fits(player, sight, heldBase, reach, ahead)) {
            Score last = score(targets, CrystalSpots.crystalCenter(heldBase), world, minimum, spotRange);
            if (last != null) held = last.damage();
        }
        AABB selfBox = extrapolated(player);
        PlacePick best = null;
        for (BlockPos base : CrystalSpots.scan(player.position(), player.getEyePosition(), range)) {
            if (refusedSpot(base, now) || !crystalRoomOpen(base)
                    || !CrystalSpots.fits(player, sight, base, reach, ahead)) continue;
            Vec3 center = CrystalSpots.crystalCenter(base);
            Score score = score(targets, center, world, minimum, spotRange);
            if (score == null) continue;
            if (best != null && best.damage() > score.damage()) continue;
            if (!CrystalRules.beatsHeld(held, base.equals(heldBase), score.damage())) continue;
            float self = selfDamage(player, selfBox, center, world);
            if (refusedPlace(player, score, self)) continue;
            CrystalSpots.Placement placement = CrystalSpots.placement(player, sight, base, AntiCheat.movementSync(), placeWallRange.getDouble());
            if (placement == null) continue;
            best = new PlacePick(base, placement, score.target(), score.damage(), score.face(), score.kills(), source);
        }
        if (best == null && basePlace.get() && canRetryBase(player, targets, world, sight, reach, ahead, minimum, spotRange, now)) {
            best = pickBase(player, targets, world, range, minimum, spotRange, selfBox, source);
        }
        return best;
    }

    /** Steady never skips a spot for an earlier click that got no crystal. */
    private boolean refusedSpot(BlockPos base, long now) {
        return !steadyOn() && awaits.refused(base, now);
    }

    private boolean steadyOn() {
        return steady.get() && !AntiCheat.movementSync();
    }

    /** Mio's room check on players: where each other player stands Extrapolation ticks ahead, at its height today. */
    private List<AABB> ahead(LocalPlayer player) {
        List<AABB> boxes = new ArrayList<>();
        int ticks = extrapolation.getInt();
        for (Player other : MC.level.players()) {
            if (other == player || !other.isAlive()) continue;
            AABB box = other.getBoundingBox();
            Vec3 motion = new Vec3(other.getX() - other.xo, other.getY() - other.yo, other.getZ() - other.zo);
            for (int tick = 1; tick <= ticks; tick++) {
                AABB moved = CrystalMath.extrapolate(box, motion, tick, next -> !MC.level.noBlockCollision(other, next));
                boxes.add(new AABB(moved.minX, box.minY, moved.minZ, moved.maxX, box.maxY, moved.maxZ));
            }
        }
        return boxes;
    }

    /** You, Extrapolation ticks ahead: a place's damage to you is judged there, a hit's where you stand. */
    private AABB extrapolated(LocalPlayer player) {
        Vec3 motion = new Vec3(player.getX() - player.xo, player.getY() - player.yo, player.getZ() - player.zo);
        return CrystalMath.extrapolate(player.getBoundingBox(), motion, extrapolation.getInt(),
                next -> !MC.level.noBlockCollision(player, next));
    }

    /** The focus among the targets; empty without one. */
    private List<Target> focused(List<Target> targets) {
        for (Target target : targets) {
            if (target.player() == focus) return List.of(target);
        }
        focus = null;
        return List.of();
    }

    private boolean refusedPlace(LocalPlayer player, Score score, float self) {
        return refused(player, score, self, minDamage.getFloat(), maxSelf.getFloat(), damageRatio.getFloat());
    }

    /** Mio's hit: as a place without the ratio, and with AntiSuicide nothing that hurts you as much unless lethal. */
    private boolean refusedHit(LocalPlayer player, Score score, float self) {
        Target target = score.target();
        if (antiSuicide.get() && score.damage() <= self && score.damage() < target.health()) return true;
        return refused(player, score, self, minBreak.getFloat(), maxSelfBreak.getFloat(), 0f);
    }

    private boolean refused(LocalPlayer player, Score score, float self, float minimum, float most, float ratio) {
        Target target = score.target();
        boolean kills = score.damage() >= target.health() && !holdsTotem(target.player());
        return CrystalRules.refused(score.damage(), self, target.health(), required(score.damage(), target, minimum),
                most, antiSuicide.get(), health(player), kills, holdsTotem(player), ratio);
    }

    /**
     * The target a crystal at {@code center} hurts most among those it deals the required damage; null for none. A
     * target further than {@code spotRange} from the base counts only when it is lethal (Mio's calculateDamage).
     */
    private Score score(List<Target> targets, Vec3 center, BlockGetter world, float minimum, double spotRange) {
        Target bestTarget = null;
        float bestDamage = 0f;
        boolean bestFace = false;
        boolean kills = false;
        Vec3 bottom = center.subtract(0.0, 1.0, 0.0);
        for (Target target : targets) {
            boolean facePlacing = facePlacing(target);
            // Nothing in the way is the most it can deal: a target that falls short even then needs no rays.
            float most = CrystalDamage.maxDamage(target.player(), target.box(), center);
            if (most < required(most, target, facePlacing, minimum) && most < target.health()) continue;
            float damage = CrystalDamage.damage(target.player(), target.box(), center, world);
            if (damage >= target.health() && !holdsTotem(target.player())) kills = true;
            boolean lethalHere = CrystalRules.lethal(damage, target.health(), lethal.getFloat());
            if (!lethalHere && damage < CrystalRules.LEAST_DAMAGE) continue;
            if (!lethalHere && feet(target.box()).distanceTo(bottom) > spotRange) continue;
            if (damage < required(damage, target, facePlacing, minimum) || (bestTarget != null && damage <= bestDamage)) continue;
            bestTarget = target;
            bestDamage = damage;
            bestFace = CrystalRules.synced(damageSync.get(), damage, minDamage.getFloat());
        }
        return bestTarget == null ? null : new Score(bestTarget, bestDamage, bestFace, kills);
    }

    private float required(float damage, Target target, boolean facePlacing, float minimum) {
        return CrystalRules.required(damage, target.health(), lethal.getFloat(), facePlacing, CrystalRules.FACE_DAMAGE, minimum);
    }

    /** {@code required} for a score, as the FacePlace state of its target stands. */
    private float required(float damage, Target target, float minimum) {
        return required(damage, target, facePlacing(target), minimum);
    }

    /**
     * 0.6 damage is enough: FacePlace is on (with DamageSync, only while KillAura has no target in reach) and the
     * target is at Health or less, an armor piece is at ArmorThreshold or less, or it holds up a shield and
     * ShieldBreaker is on; or the target stands in a nether portal, FacePlace or not.
     */
    /** DamageSync's places per second for a target: faster as its health and armor wear down. */
    private double syncSpeed(Target target) {
        float wear = CrystalRules.wear(target.health(), target.armorPercent());
        return CrystalRules.syncSpeed(CrystalRules.perSecond(placeDelay.getDouble()), wear);
    }

    private boolean facePlacing(Target target) {
        return facePlacing(target.player(), target.health(), target.armorPercent());
    }

    /** facePlacing for a player, with its health + absorption and lowest armor percent; GrimCrystal uses it too. */
    boolean facePlacing(Player player, float health, float armorPercent) {
        boolean shielding = player.isUsingItem() && player.getUseItem().is(Items.SHIELD);
        boolean on = facePlace.get() && (!damageSync.get() || !auraInReach());
        return CrystalRules.facePlacing(on, health, faceHealth.getFloat(), armorPercent,
                armorThreshold.getFloat(), shielding, shieldBreaker.get())
                || MC.level.getBlockState(player.blockPosition()).is(Blocks.NETHER_PORTAL);
    }

    private static boolean auraInReach() {
        KillAura aura = Manager.MODULE.get(KillAura.class);
        return aura != null && aura.isEnabled() && aura.targetInReach();
    }

    private static Vec3 feet(AABB box) {
        return new Vec3((box.minX + box.maxX) / 2.0, box.minY, (box.minZ + box.maxZ) / 2.0);
    }

    /** Your damage from a crystal at {@code center}, with you in {@code box}. */
    private static float selfDamage(LocalPlayer player, AABB box, Vec3 center, BlockGetter world) {
        return CrystalDamage.damage(player, box, center, world);
    }

    /**
     * The hit on {@code box} goes through. Grim: the aim's ray reaches it within vanilla reach. Otherwise BreakRange to
     * the crystal's feet (Mio's), the server's attack range, and past BreakWallRange a clear line.
     */
    private boolean canHit(LocalPlayer player, AABB box, float[] aim, BlockGetter sight) {
        Vec3 eye = player.getEyePosition();
        if (AntiCheat.movementSync()) {
            double reach = Math.min(breakRange.getDouble(), player.entityInteractionRange());
            return CrystalSpots.rayHits(eye, aim, box, reach, sight, player);
        }
        double distance = eye.distanceTo(feet(box));
        if (distance > breakRange.getDouble() || !player.isWithinAttackRange(player.getActiveItem(), box, 3.0)) return false;
        return distance <= breakWallRange.getDouble() || CrystalSpots.canSee(eye, box, sight, player);
    }

    /** Facing the crystal's box centre. */
    static float[] breakAim(LocalPlayer player, EndCrystal crystal) {
        Vec3 eye = player.getEyePosition();
        Vec3 centre = crystal.getBoundingBox().getCenter();
        return RotationMath.rotation(eye.x, eye.y, eye.z, centre.x, centre.y, centre.z);
    }

    // ---- The aim ----

    /**
     * Grim: one aim for both actions; nothing goes while the aim is not this tick's (Phase's pearl). Grim off: Rotate
     * Normal aims at the place, else at the crystal.
     */
    private void aim(LocalPlayer player, BlockGetter sight) {
        if (AntiCheat.movementSync()) {
            float[] awaiting = awaitAim(player, sight);
            if (awaiting != null) placePick = null;
            float[] aim = awaiting != null ? awaiting : grimAim(player, sight);
            if (aim == null) return;
            float[] face = sendable(player, aim);
            AimArbiter.request(this, AimArbiter.AUTO_CRYSTAL, face[0], face[1]);
            if (AimArbiter.current() == null || AimArbiter.outranked(this)) {
                breakPick = null;
                placePick = null;
            }
            return;
        }
        if (rotate.get() != Rotate.Normal) return;
        float[] aim = placePick != null ? placeAim(player, placePick) : breakPick != null ? breakPick.aim() : null;
        if (aim == null) return;
        float[] face = sendable(player, aim);
        AimArbiter.request(this, AimArbiter.AUTO_CRYSTAL, face[0], face[1]);
    }

    /**
     * Grim: the crystal just placed on this tick's place spot has not appeared yet, so a click there again does nothing.
     * The aim waits on where it will appear instead, so Instant hits it at the next tick HEAD with the aim already
     * sent. Null when nothing is awaited, a hit is due, or the ray would not reach it.
     */
    private float[] awaitAim(LocalPlayer player, BlockGetter sight) {
        if (awaitedBase != null && System.currentTimeMillis() > awaitedUntilMs) awaitedBase = null;
        if (awaitedBase == null || breakPick != null || placePick == null || !placePick.base().equals(awaitedBase)) return null;
        if (!breakCrystals.get() || !instant.get()) return null;
        Vec3 eye = player.getEyePosition();
        AABB box = CrystalSpots.crystalBox(awaitedBase);
        Vec3 centre = box.getCenter();
        float[] aim = RotationMath.rotation(eye.x, eye.y, eye.z, centre.x, centre.y, centre.z);
        double reach = Math.min(breakRange.getDouble(), player.entityInteractionRange());
        return CrystalSpots.rayHits(eye, aim, box, reach, sight, player) ? aim : null;
    }

    /**
     * The aim as it leaves the module: the yaw within 180 degrees of the last yaw the server got, as the real yaw is
     * unbounded and a lap's jump trips Grim's AimModulo360. The ray is the same.
     */
    static float[] sendable(LocalPlayer player, float[] aim) {
        float ref = ((LocalPlayerAccessor) player).vanita$getYRotLast();
        return new float[]{ref + Mth.wrapDegrees(aim[0] - ref), aim[1]};
    }

    /**
     * Grim's aim for this tick. With both picks the place aim goes first: when its ray also crosses the crystal, one aim
     * does both. Otherwise the break aim goes, and the place stays only when that same ray reaches its base.
     */
    private float[] grimAim(LocalPlayer player, BlockGetter sight) {
        if (breakPick == null) return placePick == null ? null : placeAim(player, placePick);
        if (placePick == null) return breakPick.aim();
        float[] placeAim = placeAim(player, placePick);
        double reach = Math.min(breakRange.getDouble(), player.entityInteractionRange());
        if (CrystalSpots.rayHits(player.getEyePosition(), placeAim, breakPick.crystal().getBoundingBox(), reach, sight, player)) {
            breakPick = new BreakPick(breakPick.crystal(), placeAim, breakPick.kills());
            return placeAim;
        }
        float[] breakAim = breakPick.aim();
        if (placePick.basePlan() != null) {
            placePick = null;
            return breakAim;
        }
        BlockHitResult hit = CrystalSpots.hitAlong(player, sight, placePick.base(), breakAim);
        placePick = hit == null ? null : new PlacePick(placePick.base(), new CrystalSpots.Placement(hit, breakAim),
                placePick.target(), placePick.damage(), placePick.face(), placePick.kills(), placePick.source());
        return breakAim;
    }

    private static float[] placeAim(LocalPlayer player, PlacePick pick) {
        return placeAim(player.getEyePosition(), pick.placement(), pick.basePlan());
    }

    static float[] placeAim(Vec3 eye, CrystalSpots.Placement placement,
                            BlockPlacer.Placement basePlan) {
        if (basePlan == null) return placement.aim();
        Vec3 hit = basePlan.hit();
        return RotationMath.rotation(eye.x, eye.y, eye.z, hit.x, hit.y, hit.z);
    }

    // ---- The actions ----

    /**
     * MixinLocalPlayer, end of LocalPlayer.sendChanges: the movement packet with the aim is out. Grim acts at the next tick
     * HEAD instead, as its Post check flags actions sent after the movement packet.
     */
    public static void afterTick() {
        AutoCrystal module = INSTANCE;
        if (module == null || !module.isEnabled()) return;
        module.act();
    }

    /**
     * This tick's hit, then the place and its predicted hits; the gone blocks end with the tick. Grim: the picks wait
     * for the next tick HEAD (beforeTick), checked against the last-sent position and rotation, and the gone blocks
     * with them.
     */
    private void act() {
        BreakPick breaking = breakPick;
        PlacePick placing = placePick;
        breakPick = null;
        placePick = null;
        if (AntiCheat.movementSync()) {
            pendingBreak = breaking;
            pendingPlace = placing;
            return;
        }
        try {
            LocalPlayer player = MC.player;
            if (!canAct(player)) return;
            actOn(player, breaking, true, placing);
        } finally {
            gone.clear();
        }
    }

    /**
     * MixinLocalPlayer, LocalPlayer.tick HEAD: this tick's pongs are out and its movement packet is not. Grim acts
     * here, on last tick's picks and the crystals spawned since, checked against the last-sent position and rotation,
     * as Grim's Post check flags actions sent after the movement packet.
     */
    public static void beforeTick() {
        AutoCrystal module = INSTANCE;
        if (module == null || !module.isEnabled()) return;
        if (AntiCheat.movementSync()) {
            module.grim.preTick();
            return;
        }
        module.actSent();
    }

    /**
     * Grim: last tick's hit and place, then Instant on the crystals spawned since, all from where the server has you.
     * A hit whose ray misses the crystal now goes no more; a place whose ray misses the base is dropped. The gone
     * blocks end here.
     */
    private void actSent() {
        BreakPick breaking = pendingBreak;
        PlacePick placing = pendingPlace;
        pendingBreak = null;
        pendingPlace = null;
        if (!AntiCheat.movementSync()) {
            // Grim was turned off after last tick's afterTick: what it left waiting goes.
            pendingInstant.clear();
            return;
        }
        try {
            LocalPlayer player = MC.player;
            if (player != levelPlayer || MC.level != level || !canAct(player)) return;
            Sent sent = sent(player);
            CrystalDamage.View sight = new CrystalDamage.View(MC.level, sightIgnored(), false);
            double reach = Math.min(breakRange.getDouble(), player.entityInteractionRange());
            boolean reaches = breaking != null
                    && CrystalSpots.rayHits(sent.eye(), sent.aim(), breaking.crystal().getBoundingBox(), reach, sight, player);
            if (placing != null && placing.basePlan() == null) {
                BlockHitResult hit = CrystalSpots.hitAlong(sent.eye(), sent.aim(), player.blockInteractionRange(), sight,
                        placing.base(), player);
                BlockHitResult picked = placing.placement().hit();
                if (hit == null) {
                    placing = null;
                } else if (!hit.getLocation().equals(picked.getLocation()) || hit.getDirection() != picked.getDirection()) {
                    placing = new PlacePick(placing.base(), new CrystalSpots.Placement(hit, sent.aim()), placing.target(),
                            placing.damage(), placing.face(), placing.kills(), placing.source());
                }
            }
            // Sequential: the crystals that spawned are hit first, so the place that follows finds its spot free.
            if (sequential.get()) instants(player);
            actOn(player, breaking, reaches, placing);
            if (!sequential.get()) instants(player);
        } finally {
            pendingInstant.clear();
            gone.clear();
        }
    }

    /** Grim: Instant on the crystals spawned since the last beforeTick. */
    private void instants(LocalPlayer player) {
        for (EndCrystal crystal : pendingInstant) {
            if (!crystal.isRemoved()) instant(player, crystal);
        }
    }

    /**
     * The hit ({@code reaches}: its ray still reaches the crystal), then the place and its predicted hits. The spot stays
     * picked with a crystal on it, but the place waits while that crystal is whole and not on its way out: the server
     * would refuse it.
     */
    private void actOn(LocalPlayer player, BreakPick breaking, boolean reaches, PlacePick placing) {
        actOn(player, breaking, reaches, placing, false);
    }

    private void actOn(LocalPlayer player, BreakPick breaking, boolean reaches, PlacePick placing, boolean afterHit) {
        long now = System.currentTimeMillis();
        int latency = latency(player);
        boolean broke = false;
        if (breaking != null && reaches && !breaking.crystal().isRemoved()
                && attack(player, new int[]{breaking.crystal().getId()}, breaking.aim(), now)) {
            broke = true;
            noteHit(breaking.crystal(), now);
            if (dropsRisk(player, breaking.crystal().position(), breaking.kills())) dropsUntilMs = now + latency + DROPS_MARGIN_MS;
        }
        if (placing == null) return;
        if (placing.basePlan() != null) {
            runForcedPlacement(player, placing);
            return;
        }
        EndCrystal hit = broke ? breaking.crystal() : null;
        // Steady clicks anyway: once the crystal there is gone on the server, the next click lands without a wait.
        if (!steadyOn()) {
            if (!MC.level.getEntitiesOfClass(EndCrystal.class, CrystalSpots.room(placing.base()), crystal -> crystal.isAlive() && crystal != hit
                    && !inhibitor.recentlyHit(crystal.getId(), now, latency + INHIBIT_MARGIN_MS)).isEmpty()) return;
            awaits.expire(now);
            if (awaits.roomTaken(placing.base()) || awaits.refused(placing.base(), now)) return;
        }
        if (!placeRate.allows(now, placeLimit.getInt())) return;
        if (place(player, placing)) {
            lastPlaceMs = now;
            placeRate.placed(now);
            // Predict hits the crystal on its way and places again before it shows: nothing to await then.
            if (!predict.get()) {
                // A click right after a hit mostly gets no crystal (see CrystalAwaits): waiting the margin on it
                // blocked the room for two ticks each time, which showed as stutter. It waits the ping only.
                boolean refusable = !broke && !afterHit && !justHit(placing.base(), now, latency);
                awaits.clicked(placing.base(), now, now + latency + (refusable ? AWAIT_MARGIN_MS : 0L), refusable);
            }
            if (AntiCheat.movementSync()) {
                awaitedBase = placing.base();
                awaitedUntilMs = now + latency + AWAIT_MARGIN_MS;
            }
            show(placing, now);
            if (predict.get()) predict(player, placing, now, latency);
        }
    }

    /**
     * BasePlace: the obsidian goes in with the slot swap, the crystal on it in a later tick, once the block is there and
     * the place picks it like any other base. A refused swap sends nothing and starts no Delay.
     */
    private void runForcedPlacement(LocalPlayer player, PlacePick pick) {
        int obbySlot = pick.obbySlot();
        if (obbySlot < 0 || !InventorySwap.ready(player, obbySlot)) return;
        int held = player.getInventory().getSelectedSlot();
        boolean sent = InventorySwap.fromInventory(obbySlot)
                ? HotbarSwap.run(SwapMode.Alt, obbySlot, () -> BlockPlacer.place(player, pick.basePlan(), held))
                : HotbarSwap.run(swap.get(), obbySlot, () -> BlockPlacer.place(player, pick.basePlan(), obbySlot));
        if (!sent) return;
        // A Normal swap stays on the obsidian: the held slot comes back, as the crystal goes from there.
        if (player.getInventory().getSelectedSlot() != held) HotbarSwap.select(held);
        baseTimerMs = System.currentTimeMillis();
        lastForcedBase = pick.base();
    }

    /**
     * BasePlace, when no obsidian or bedrock spot is good enough: the replaceable block where obsidian would hold the
     * crystal that hurts a target most, by the same MinDamage and refusals as any place. The base goes no higher than
     * 1.5 over the target's feet, not into you or a target, with the crystal's room free, and with a block to place it
     * on unless Air.
     */
    private PlacePick pickBase(LocalPlayer player, List<Target> targets, BlockGetter world, double range, float minimum,
                               double spotRange, AABB selfBox, Source source) {
        int obbySlot = -1;
        int obbyEnd = baseSearchEnd(swap.get());
        for (int slot = 0; slot < obbyEnd; slot++) {
            if (player.getInventory().getItem(slot).is(Items.OBSIDIAN)) {
                obbySlot = slot;
                break;
            }
        }
        if (obbySlot < 0) return null;
        ItemStack obsidian = player.getInventory().getItem(obbySlot);
        PlacePick best = null;
        for (BlockPos base : CrystalSpots.scan(player.position(), player.getEyePosition(), range)) {
            if (!MC.level.getBlockState(base).canBeReplaced()) continue;
            if (!MC.level.isInsideBuildHeight(base.above().getY()) || !MC.level.getBlockState(base.above()).isAir()) continue;
            AABB block = new AABB(base);
            if (selfBox.intersects(block) || player.getBoundingBox().intersects(block) || touchesTarget(targets, block)) continue;
            if (!MC.level.getEntities((Entity) null, CrystalSpots.room(base), e -> e.isAlive() && !e.isSpectator()).isEmpty()) continue;
            Vec3 center = CrystalSpots.crystalCenter(base);
            Score score = score(targets, center, world, minimum, spotRange);
            if (score == null || base.getY() > score.target().player().getY() + 1.5) continue;
            if (best != null && best.damage() >= score.damage()) continue;
            if (refusedPlace(player, score, selfDamage(player, selfBox, center, world))) continue;
            BlockPlacer.Placement plan = BlockPlacer.plan(player, base, obsidian, basePlaceAir.get());
            if (plan == null) continue;
            best = new PlacePick(base, null, score.target(), score.damage(), score.face(), score.kills(), source, plan, obbySlot);
        }
        return best;
    }

    /** A target, where it stands or Extrapolation ticks ahead, is in {@code block}. */
    private static boolean touchesTarget(List<Target> targets, AABB block) {
        for (Target target : targets) {
            if (target.player().getBoundingBox().minmax(target.box()).intersects(block)) return true;
        }
        return false;
    }

    /**
     * A new base waits while the last one still holds a good spot (its crystal comes next), and else for Delay, at
     * least a tick, since the last base placed or crystal hit.
     */
    private boolean canRetryBase(LocalPlayer player, List<Target> targets, BlockGetter world, BlockGetter sight, double reach,
                                 List<AABB> ahead, float minimum, double spotRange, long now) {
        if (targets.isEmpty()) return false;
        BlockPos last = lastForcedBase;
        if (last != null && crystalRoomOpen(last) && CrystalSpots.fits(player, sight, last, reach, ahead)
                && player.getEyePosition().distanceTo(Vec3.atCenterOf(last)) <= placeRange.getDouble()
                && score(targets, CrystalSpots.crystalCenter(last), world, minimum, spotRange) != null) {
            return false;
        }
        return now - baseTimerMs >= Math.max(50L, basePlaceDelay.getInt());
    }

    /**
     * Hits the IDs, each with its swing, like vanilla's attack; under Weakness AntiWeakness swaps a weapon in first.
     * False when the hit cannot go now: no weapon that deals damage, a swap in the way, a piercing weapon in hand, or
     * an AutoExp bottle already out this tick.
     */
    private boolean attack(LocalPlayer player, int[] targetIds, float[] aim, long now) {
        if (swapPenalized(now)) return false;
        // AutoExp's bottle went out this tick: Grim cancels an attack after a use (PacketOrderI).
        if (AutoExp.threwThisTick()) return false;
        int slot = -1;
        if (needsWeapon(player)) {
            if (antiWeakness.get() == SwapMode.None) return false;
            slot = weaponSlot(player, antiWeakness.get(), fallsBackToInventory(antiWeakness.get()));
            if (slot == -1) return false;
            if (!InventorySwap.ready(player, slot)) return false;
            if (slot != player.getInventory().getSelectedSlot() && !canSwapNow(player)) {
                // A held swap is in the way: tell its holder, as source() does.
                if (HotbarSwap.pending()) HotbarSwap.want(this);
                return false;
            }
        }
        ItemStack hitWith = slot == -1 ? player.getMainHandItem() : player.getInventory().getItem(slot);
        if (hitWith.has(DataComponents.PIERCING_WEAPON)) return false;
        int originalSlot = player.getInventory().getSelectedSlot();
        // A main inventory weapon always swaps with Alt.
        SwapMode mode = InventorySwap.mode(slot, antiWeakness.get());
        Runnable hitAction = () -> {
            ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$syncSlot();
            if (!AntiCheat.movementSync() && rotate.get() == Rotate.Packet) {
                float[] face = sendable(player, aim);
                AimArbiter.sendNow(face[0], face[1]);
            }
            lastBreakMs = now;
            for (int id : targetIds) {
                MC.getConnection().send(EntityIds.attackPacket(id));
                Swings.attack(player);
                CombatLogger.acAttack(id, BlockPos.ZERO, 0);
            }
            player.resetAttackStrengthTicker();
        };
        boolean sent;
        if (mode == SwapMode.Normal) {
            if (slot >= 0) HotbarSwap.select(slot);
            hitAction.run();
            sent = true;
        } else if (mode == SwapMode.SilentVisual) {
            if (slot >= 0) HotbarSwap.select(slot);
            try {
                hitAction.run();
            } finally {
                if (slot >= 0 && slot != originalSlot) HotbarSwap.select(originalSlot);
            }
            sent = true;
        } else {
            sent = HotbarSwap.run(mode, slot, hitAction);
        }
        if (!sent) return false;
        for (int id : targetIds) inhibitor.hit(id, now);
        return true;
    }

    /** Clicks the base: offhand or main-hand crystals as they are, otherwise swapped in by Swap. */
    private boolean place(LocalPlayer player, PlacePick pick) {
        if (swapPenalized(System.currentTimeMillis())) return false;
        Source source = pick.source();
        BlockPos above = pick.base().above();
        if (MC.level.getBlockState(above).is(Blocks.FIRE)) {
            // Mio's: the fire goes first, and the crystal follows once it is out.
            MC.getConnection().send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, above, Direction.DOWN));
            MC.getConnection().send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, above, Direction.DOWN));
            return false;
        }
        // KillAura's hit ran just before and may have changed the hand.
        ItemStack crystals = source.slot() >= 0 ? player.getInventory().getItem(source.slot()) : player.getItemInHand(source.hand());
        if (!crystals.is(Items.END_CRYSTAL)) return false;
        Runnable click = () -> {
            if (!AntiCheat.movementSync() && rotate.get() == Rotate.Packet) {
                float[] face = sendable(player, pick.placement().aim());
                AimArbiter.sendNow(face[0], face[1]);
            }
            MultiPlayerGameModeAccessor gameMode = (MultiPlayerGameModeAccessor) MC.gameMode;
            if (source.hand() == InteractionHand.MAIN_HAND) gameMode.vanita$syncSlot();
            gameMode.vanita$startPrediction(MC.level, sequence -> new ServerboundUseItemOnPacket(source.hand(), pick.placement().hit(), sequence));
            Swings.use(player, source.hand());
            CombatLogger.acPlace(pick.base(), pick.placement().hit().getDirection(), pick.damage(), 0, player.getYRot(), player.getXRot());
        };
        if (source.slot() < 0) {
            click.run();
            return true;
        }
        if (!InventorySwap.ready(player, source.slot())) return false;
        if (!canSwapNow(player)) return false;
        int originalSlot = player.getInventory().getSelectedSlot();
        // Crystals in the main inventory always swap with Alt.
        SwapMode mode = InventorySwap.mode(source.slot(), swap.get());
        if (mode == SwapMode.Normal) {
            HotbarSwap.select(source.slot());
            click.run();
            MultiTask.swappedWhileEating(player, SwapMode.Normal, false);
            return true;
        } else if (mode == SwapMode.SilentVisual) {
            HotbarSwap.select(source.slot());
            try {
                click.run();
            } finally {
                HotbarSwap.select(originalSlot);
            }
            return true;
        } else {
            return HotbarSwap.run(MultiTask.eatSafe(player, mode), source.slot(), click);
        }
    }

    /**
     * Hits the IDs the crystal just placed may get, highest first so its own explosion comes after every guess.
     * AntiKick skips it near items, orbs, bottles or arrows, when the spot kills a target without a totem, or while a
     * hit of ours may still drop items.
     */
    private void predict(LocalPlayer player, PlacePick pick, long now, int latency) {
        if (antiKick.get() && !EntityIds.safeToPredict(riskyNearby(player), pick.kills(), now < dropsUntilMs)) return;
        int[] next = ids.next(predictions.getInt(), player.getId());
        if (next.length == 0) return;
        CrystalDamage.View sight = new CrystalDamage.View(MC.level, sightIgnored(), false);
        if (!canHit(player, CrystalSpots.crystalBox(pick.base()), pick.placement().aim(), sight)) return;
        int[] highestFirst = new int[next.length];
        for (int i = 0; i < next.length; i++) highestFirst[i] = next[next.length - 1 - i];
        if (!attack(player, highestFirst, pick.placement().aim(), now)) return;
        // The crystal most likely took the first ID; the next prediction starts after it.
        ids.seen(next[0]);
        if (dropsRisk(player, CrystalSpots.crystalCenter(pick.base()), pick.kills())) dropsUntilMs = now + latency + DROPS_MARGIN_MS;
    }

    /**
     * Every spawn moves the ID counter; Instant hits a crystal worth breaking the moment it appears. Grim queues it for
     * the next tick HEAD, as a hit sent now, after the movement packet and before the next pong, fails its Post check.
     */
    private void onSpawn(EntityEvent.Spawn event) {
        followLevel();
        Entity entity = event.entity();
        ids.seen(entity.getId());
        if (AntiCheat.movementSync()) return;
        if (entity instanceof EndCrystal) {
            BlockPos base = BlockPos.containing(entity.position()).below();
            awaits.spawned(base);
            if (base.equals(awaitedBase)) awaitedBase = null;
            if (deflectSpawn((EndCrystal) entity)) return;
        }
        if (!(entity instanceof EndCrystal crystal) || !breakCrystals.get() || !instant.get()) return;
        LocalPlayer player = MC.player;
        if (!canAct(player)) return;
        if (!whileEating.get() && player.isUsingItem()) return;
        if (AntiCheat.movementSync()) {
            pendingInstant.add(crystal);
            return;
        }
        instant(player, crystal);
    }

    /** Instant's hit on a crystal worth breaking. Grim checks it from the last position and rotation sent. */
    private void instant(LocalPlayer player, EndCrystal crystal) {
        long now = System.currentTimeMillis();
        if (!CrystalRules.elapsed(now, lastBreakMs, breakDelay.getDouble())) return;
        int latency = latency(player);
        if (inhibit.get() && !inhibitor.allows(crystal.getId(), now, latency + INHIBIT_MARGIN_MS)) return;
        CrystalDamage.View sight = new CrystalDamage.View(MC.level, sightIgnored(), false);
        float[] aim;
        if (AntiCheat.movementSync()) {
            // The server checks the hit from the last position and rotation it got.
            Sent sent = sent(player);
            aim = sent.aim();
            double reach = Math.min(breakRange.getDouble(), player.entityInteractionRange());
            if (!CrystalSpots.rayHits(sent.eye(), aim, crystal.getBoundingBox(), reach, sight, player)) return;
        } else {
            aim = breakAim(player, crystal);
            if (!canHit(player, crystal.getBoundingBox(), aim, sight)) return;
        }
        CrystalDamage.View world = new CrystalDamage.View(MC.level, gone, terrain.get(), TERRAIN_RESISTANCE);
        Score score = score(focused(targets(player)), crystal.position(), world, minBreak.getFloat(), Double.MAX_VALUE);
        if (score == null || refusedHit(player, score, selfDamage(player, player.getBoundingBox(), crystal.position(), world))) return;
        if (!attack(player, new int[]{crystal.getId()}, aim, now)) return;
        noteHit(crystal, now);
        if (dropsRisk(player, crystal.position(), score.kills())) dropsUntilMs = now + latency + DROPS_MARGIN_MS;
        // Grim places in beforeTick, right after its instants.
        if (sequential.get() && !AntiCheat.movementSync()) followUp(player, latency);
    }

    /**
     * Sequential (Mio's): the hit is out, and the server kills the crystal before a click sent after it, so the next
     * crystal goes now instead of on the next tick, which may come after the server's. The spot is picked afresh; the
     * just-hit crystal counts as gone (actOn). Faceplace crystals under DamageSync keep their slower pace.
     */
    private void followUp(LocalPlayer player, int latency) {
        if (!place.get() || !CrystalRules.elapsed(System.currentTimeMillis(), lastPlaceMs, placeDelay.getDouble())) return;
        Source source = source(player);
        if (source == null) return;
        List<Target> targets = targets(player);
        if (targets.isEmpty()) return;
        CrystalDamage.View sight = new CrystalDamage.View(MC.level, sightIgnored(), false);
        CrystalDamage.View world = new CrystalDamage.View(MC.level, placeIgnored(latency), terrain.get(), TERRAIN_RESISTANCE);
        PlacePick pick = pickPlace(player, targets, world, sight, source);
        if (pick == null || (pick.face() && damageSync.get())) return;
        heldBase = pick.base();
        focus = pick.target().player();
        actOn(player, null, false, pick, true);
    }

    /**
     * MinePlace: the primary's break just went out, before this tick's beforeMove, and the server handles it before
     * this tick's packets, so the block counts as air. The secondary is finished in the server's own tick: the module
     * waits for the client to see air.
     */
    private void onBroken(MineEvent.Broken event) {
        // AntiFeetPlace puts glass in the enemy's broken surround first; the crystal goes in when that glass breaks.
        if (AntiFeetPlace.claims(event)) return;
        if (minePlace.get() && !event.delayed() && !AntiCheat.movementSync()) gone.add(event.pos().immutable());
    }

    /** AntiKick: the explosion at {@code center} may drop items (a kill, a broken block) that take the next IDs. */
    private boolean dropsRisk(LocalPlayer player, Vec3 center, boolean kills) {
        if (!predict.get() || !antiKick.get()) return false;
        return kills || CrystalSpots.breaksBlocksNear(player.getEyePosition(), center, MC.level);
    }

    /** AntiKick: an entity whose hit kicks you (an item, an XP orb, a thrown bottle, an arrow) is close. */
    private static boolean riskyNearby(LocalPlayer player) {
        return !MC.level.getEntities(player, player.getBoundingBox().inflate(RISKY_RANGE),
                entity -> entity instanceof ItemEntity || entity instanceof ExperienceOrb
                        || entity instanceof ThrownExperienceBottle || entity instanceof AbstractArrow).isEmpty();
    }

    /** The hand deals no damage (Weakness): the server's hit would leave the crystal whole. */
    static boolean needsWeapon(LocalPlayer player) {
        return player.getAttributeValue(Attributes.ATTACK_DAMAGE) <= 0.0;
    }

    /**
     * The slot whose item makes the hit deal damage: the highest flat attack damage bonus in the hotbar (the whole
     * inventory for Alt; the main inventory when {@code inventory} and the hotbar has none), never a piercing weapon;
     * -1 when none is enough.
     */
    static int weaponSlot(LocalPlayer player, SwapMode mode, boolean inventory) {
        double base = player.getAttributeValue(Attributes.ATTACK_DAMAGE) - attackDamageBonus(player.getMainHandItem());
        int end = mode == SwapMode.Alt ? Inventory.INVENTORY_SIZE : Inventory.getSelectionSize();
        int best = weaponIn(player, base, 0, end);
        if (best == -1 && inventory) best = weaponIn(player, base, Inventory.getSelectionSize(), Inventory.INVENTORY_SIZE);
        return best;
    }

    /** {@link #weaponSlot}'s pick among slots {@code from} to {@code end}, exclusive. */
    private static int weaponIn(LocalPlayer player, double base, int from, int end) {
        int best = -1;
        double bestBonus = 0.0;
        for (int slot = from; slot < end; slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.has(DataComponents.PIERCING_WEAPON)) continue;
            double bonus = attackDamageBonus(stack);
            if (base + bonus > 0.0 && (best == -1 || bonus > bestBonus)) {
                best = slot;
                bestBonus = bonus;
            }
        }
        return best;
    }

    /** The item's flat attack damage bonus in the main hand; a netherite sword's is 7. */
    private static double attackDamageBonus(ItemStack stack) {
        double[] bonus = {0.0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_DAMAGE) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
                bonus[0] += modifier.amount();
            }
        });
        return bonus[0];
    }

    // ---- Render ----

    /** The render follows the place spot; a new spot slides from where the box is drawn now. */
    /** GrimCrystal: draws the spot it just placed on. */
    void showGrim(BlockPos base, float damage) {
        long now = System.currentTimeMillis();
        if (!base.equals(shownPos)) {
            shownFrom = shownPos != null && alpha(now) > 0f ? drawnBox(now) : null;
            shownPos = base;
            shownSince = now;
        }
        shownUntil = now;
        shownDamage = damage;
    }

    private void show(PlacePick pick, long now) {
        if (!pick.base().equals(shownPos)) {
            shownFrom = shownPos != null && alpha(now) > 0f ? drawnBox(now) : null;
            shownPos = pick.base();
            shownSince = now;
        }
        shownUntil = now;
        shownDamage = pick.damage();
        shownTarget = pick.target().player();
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (!render.get()) return;
        circle.render(event, shownTarget != null && alpha(System.currentTimeMillis()) > 0f ? shownTarget : null);
        RenderMode mode = renderMode.get();
        if (mode == RenderMode.None || shownPos == null) return;
        long now = System.currentTimeMillis();
        float alpha = alpha(now);
        if (alpha <= 0f) return;
        AABB box = drawnBox(now);
        if (mode != RenderMode.Outline) {
            try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
                fills.box(box, faded(fill.get(), alpha));
            }
        }
        if (mode != RenderMode.Fill) {
            try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
                lines.box(box, faded(outline.get(), alpha), lineWidth.getFloat());
            }
        }
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        if (!render.get()) return;
        if (!showDamage.get() || renderMode.get() == RenderMode.None || shownPos == null) return;
        long now = System.currentTimeMillis();
        int alpha = Math.round(255 * alpha(now));
        // Text below this alpha is drawn opaque by vanilla.
        if (alpha < 5) return;
        Optional<Vector3f> screen = WorldToScreen.projectToGui(drawnBox(now).getCenter());
        if (screen.isEmpty()) return;
        Vector3f point = screen.get();
        String text = String.format(Locale.ROOT, "%.1f", shownDamage);
        Manager.FONT.centered(event.context(), text, point.x, point.y - Manager.FONT.height() / 2f, (alpha << 24) | 0xFFFFFF, true);
    }

    /** 1 when a crystal is placed on the spot and RENDER_HOLD_MS after, then down to 0 over Fade. */
    private float alpha(long now) {
        long since = now - shownUntil - RENDER_HOLD_MS;
        if (since <= 0L) return 1f;
        long fadeMs = fade.getLong();
        return fadeMs <= 0L ? 0f : Math.max(0f, 1f - since / (float) fadeMs);
    }

    /** The spot's block, with Slide on its way from the last box over SLIDE_MS. */
    private AABB drawnBox(long now) {
        AABB target = new AABB(shownPos);
        if (!slide.get() || shownFrom == null) return target;
        float t = Math.min(1f, (now - shownSince) / (float) SLIDE_MS);
        if (t >= 1f) return target;
        return new AABB(Mth.lerp(t, shownFrom.minX, target.minX), Mth.lerp(t, shownFrom.minY, target.minY),
                Mth.lerp(t, shownFrom.minZ, target.minZ), Mth.lerp(t, shownFrom.maxX, target.maxX),
                Mth.lerp(t, shownFrom.maxY, target.maxY), Mth.lerp(t, shownFrom.maxZ, target.maxZ));
    }

    /** ARGB: the colour with its alpha scaled by the fade. */
    private static int faded(Color color, float alpha) {
        int a = Math.round(color.getAlpha() * alpha);
        return (a << 24) | (color.getRGB() & 0x00FFFFFF);
    }

    // ---- Targets, crystals and state ----

    /** Living enemies within EnemyRange: not you, not spectators, not friends. FakePlayer counts. */
    private List<Target> targets(LocalPlayer player) {
        double range = enemyRange.getDouble();
        List<Target> targets = new ArrayList<>();
        for (Player other : MC.level.players()) {
            if (other == player || !other.isAlive() || other.isSpectator()) continue;
            if (Manager.FRIEND.contains(other.getGameProfile().name()) || player.distanceTo(other) > range) continue;
            Vec3 motion = new Vec3(other.getX() - other.xo, other.getY() - other.yo, other.getZ() - other.zo);
            AABB box = CrystalMath.extrapolate(other.getBoundingBox(), motion, extrapolation.getInt(),
                    moved -> !MC.level.noBlockCollision(other, moved));
            targets.add(new Target(other, box, health(other), CrystalRules.lowestArmorPercent(other)));
        }
        targets.sort(java.util.Comparator.comparingDouble(t -> player.distanceToSqr(t.player())));
        return targets;
    }

    /** Blocks ignored for line-of-sight checks: gone blocks, own burrow blocks, and AntiSurround blocks being mined. */
    private Set<BlockPos> sightIgnored() {
        Set<BlockPos> set = new HashSet<>(gone);
        if (MC.player != null && MC.level != null) {
            BlockPos feet = BlockPos.containing(MC.player.getX(), MC.player.getY(), MC.player.getZ());
            BlockState feetState = MC.level.getBlockState(feet);
            if (!feetState.isAir() && !feetState.canBeReplaced()) set.add(feet);
            BlockPos head = BlockPos.containing(MC.player.getX(), MC.player.getEyeY(), MC.player.getZ());
            BlockState headState = MC.level.getBlockState(head);
            if (!headState.isAir() && !headState.canBeReplaced()) set.add(head);
        }
        if (antiSurround.get()) {
            for (Speedmine.MineView view : new Speedmine.MineView[]{Speedmine.primary(), Speedmine.secondary()}) {
                if (view != null && (view.instant() || view.progress01() >= antiSurroundCompletion.getInt() / 100.0f)) {
                    set.add(view.pos());
                }
            }
        }
        return set;
    }

    /** The gone blocks, plus with MineIgnore the blocks Speedmine breaks within the ping. */
    private Set<BlockPos> placeIgnored(int latency) {
        Set<BlockPos> ignored = sightIgnored();
        if (mineIgnore.get()) {
            for (Speedmine.MineView view : new Speedmine.MineView[]{Speedmine.primary(), Speedmine.secondary()}) {
                if (view != null && CrystalRules.mineIgnored(view.ticksLeft(), latency)) ignored.add(view.pos());
            }
        }
        return ignored;
    }

    /** Damage and sight may anticipate a mine, but a crystal still needs a free block above its base. */
    private boolean crystalRoomOpen(BlockPos base) {
        BlockPos above = base.above();
        return crystalRoomOpen(MC.level.getBlockState(above), gone.contains(above));
    }

    static boolean crystalRoomOpen(BlockState above, boolean brokenThisTick) {
        return above.isAir() || above.is(Blocks.FIRE) || brokenThisTick;
    }

    /** Where the crystals come from: the offhand, the main hand, or a slot Swap can put in hand now; null for none. */
    private Source source(LocalPlayer player) {
        if (player.getOffhandItem().is(Items.END_CRYSTAL)) return new Source(InteractionHand.OFF_HAND, -1);
        if (player.getMainHandItem().is(Items.END_CRYSTAL)) return new Source(InteractionHand.MAIN_HAND, -1);
        SwapMode mode = swap.get();
        if (mode == SwapMode.None) return null;
        if (mode == SwapMode.Alt && player.containerMenu != player.inventoryMenu) return null;
        int end = searchEnd(mode);
        if (mode == SwapMode.Normal && CrystalRules.swapWaits(System.currentTimeMillis(), swapDelayFromMs, swapDelay.getDouble())) return null;
        for (int slot = 0; slot < end; slot++) {
            if (!player.getInventory().getItem(slot).is(Items.END_CRYSTAL)) continue;
            if (canSwapNow(player)) return new Source(InteractionHand.MAIN_HAND, slot);
            // A held swap is in the way: tell its holder (AutoExp gives the hand up; nothing else reads this).
            if (HotbarSwap.pending()) HotbarSwap.want(this);
            return null;
        }
        return null;
    }

    /**
     * Inventory: with a hotbar Swap mode (not Alt, which already searches the whole inventory, nor None, which only
     * uses what is held), the main inventory is searched when the hotbar has none.
     */
    boolean fallsBackToInventory(SwapMode mode) {
        return inventory.get() && mode != SwapMode.None && mode != SwapMode.Alt;
    }

    /**
     * The end of a first-match search from slot 0 for {@code mode}: the whole inventory for Alt or with
     * {@link #fallsBackToInventory}, else the hotbar. The hotbar comes first either way.
     */
    private int searchEnd(SwapMode mode) {
        return mode == SwapMode.Alt || fallsBackToInventory(mode) ? Inventory.INVENTORY_SIZE : Inventory.getSelectionSize();
    }

    /**
     * The end of the base obsidian search: the whole inventory only with Inventory (Swap not None), else the hotbar,
     * Alt included, as before the option. Package-private for the tests (@VisibleForTesting).
     */
    int baseSearchEnd(SwapMode mode) {
        return inventory.get() && mode != SwapMode.None ? Inventory.INVENTORY_SIZE : Inventory.getSelectionSize();
    }

    /** Mio's process(Event_34): any slot change starts both waits, its own Normal swap included. */
    private void onSend(PacketEvent.Send event) {
        if (!MC.isSameThread() || !(event.packet() instanceof ServerboundSetCarriedItemPacket)) return;
        long now = System.currentTimeMillis();
        swapDelayFromMs = now;
        swapPenaltyFromMs = now;
    }

    private boolean swapPenalized(long now) {
        return swap.get() == SwapMode.Normal && CrystalRules.swapWaits(now, swapPenaltyFromMs, swapPenalty.getDouble());
    }

    /** {@link #canSwap}, except WhileEating lets Silent and Alt swaps go while you eat (MultiTask restarts the eat). */
    private void noteHit(EndCrystal crystal, long now) {
        hitBase = crystal.blockPosition().below();
        hitBaseMs = now;
        baseTimerMs = now;
    }

    /**
     * A click on the base of the crystal just hit, within the ping plus a margin of the hit: in the fight logs these
     * got no crystal (the retry 30 ms after the first as well), so a miss says nothing about the base, and refusing it
     * for 500 ms moved the picks around three bases.
     */
    private boolean justHit(BlockPos base, long now, int latency) {
        return base.equals(hitBase) && now - hitBaseMs <= latency + AFTER_HIT_MS;
    }

    private boolean canSwapNow(LocalPlayer player) {
        if (swap.get() == SwapMode.Normal && pauseOnHold.get()) {
            if (player.isUsingItem()) return false;
            if (MC.options != null && MC.options.keyUse.isDown()) {
                ItemStack held = player.getMainHandItem();
                if (held.has(DataComponents.FOOD) || held.has(DataComponents.CONSUMABLE)
                        || held.is(Items.ENCHANTED_GOLDEN_APPLE) || held.is(Items.GOLDEN_APPLE)
                        || held.is(Items.POTION)) {
                    return false;
                }
            }
        }
        return whileEating.get() ? canSwapBesidesEating() : canSwap(player);
    }

    /** A swap now is safe: Speedmine holds none and needs none next tick, and a main-hand eat is not in the way (MultiTask Always restarts it). */
    static boolean canSwap(LocalPlayer player) {
        return canSwapBesidesEating() && !MultiTask.eatBlocksSwap(player);
    }

    /** {@link #canSwap} without the eating check, for modules that let MultiTask decide it. */
    static boolean canSwapBesidesEating() {
        return !Speedmine.swapping() && !Speedmine.secondaryDueSoon();
    }

    private static boolean holdsTotem(Player player) {
        return player.getMainHandItem().has(DataComponents.DEATH_PROTECTION)
                || player.getOffhandItem().has(DataComponents.DEATH_PROTECTION);
    }

    static float health(LivingEntity entity) {
        return entity.getHealth() + entity.getAbsorptionAmount();
    }

    /** Inhibit keeps an ID while its crystal is still in the level. */
    private boolean alive(int id) {
        Entity entity = MC.level.getEntity(id);
        return entity != null && !entity.isRemoved();
    }

    /** A new level, a reconnect or a respawn starts over, with the IDs of the entities already there. */
    private void followLevel() {
        if (MC.level == level && MC.player == levelPlayer) return;
        reset();
        level = MC.level;
        levelPlayer = MC.player;
        if (level != null) {
            for (Entity entity : level.entitiesForRendering()) ids.seen(entity.getId());
        }
    }

    private void reset() {
        grim.reset();
        baseTimerMs = 0L;
        lastForcedBase = null;
        // Mio's reset starts SwapDelay over, not SwapPenalty.
        swapDelayFromMs = System.currentTimeMillis();
        ids.reset();
        inhibitor.clear();
        gone.clear();
        lastBreakMs = 0L;
        lastPlaceMs = 0L;
        dropsUntilMs = 0L;
        missedTicks = 0;
        breakPick = null;
        placePick = null;
        pendingBreak = null;
        pendingPlace = null;
        pendingInstant.clear();
        awaitedBase = null;
        awaits.clear();
        placeRate.clear();
        shownPos = null;
        shownTarget = null;
        shownFrom = null;
        heldBase = null;
        focus = null;
        deflectBase = null;
        deflected.clear();
    }

    /** A player that may pick and act: in a level with a connection, not a spectator, alive. */
    static boolean canAct(LocalPlayer player) {
        if (player == null || MC.level == null || MC.gameMode == null || MC.getConnection() == null
                || player.isSpectator() || !player.isAlive()) return false;
        AutoCrystal ac = INSTANCE;
        if (ac != null && ac.instantEat.get()) {
            ItemStack main = player.getMainHandItem();
            ItemStack off = player.getOffhandItem();
            boolean isFoodMain = main.is(Items.ENCHANTED_GOLDEN_APPLE) || main.is(Items.GOLDEN_APPLE) || main.is(Items.CHORUS_FRUIT) || main.has(DataComponents.FOOD) || main.has(DataComponents.CONSUMABLE);
            boolean isFoodOff = off.is(Items.ENCHANTED_GOLDEN_APPLE) || off.is(Items.GOLDEN_APPLE) || off.is(Items.CHORUS_FRUIT) || off.has(DataComponents.FOOD) || off.has(DataComponents.CONSUMABLE);
            if ((isFoodMain || isFoodOff) && (player.isUsingItem() || (MC.options != null && MC.options.keyUse.isDown()))) {
                return false;
            }
        }
        return true;
    }

    static Sent sent(LocalPlayer player) {
        LocalPlayerAccessor last = (LocalPlayerAccessor) player;
        Vec3 eye = new Vec3(last.vanita$getXLast(), last.vanita$getYLast() + player.getEyeHeight(), last.vanita$getZLast());
        return new Sent(eye, new float[]{last.vanita$getYRotLast(), last.vanita$getXRotLast()});
    }

    static int latency(LocalPlayer player) {
        PlayerInfo info = MC.getConnection() == null ? null : MC.getConnection().getPlayerInfo(player.getUUID());
        return info == null ? 0 : info.getLatency();
    }

    @Override
    public String getInfo() {
        if (AntiCheat.movementSync()) return grim.lastBestDamage() > 0f ? String.format(java.util.Locale.ROOT, "%.1f", grim.lastBestDamage()) : null;
        return shownTarget == null ? null : shownTarget.getGameProfile().name();
    }
}
