package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.lwjgl.sdl.SDLMouse;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.event.events.MineEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.grim.mine.GrimMineCore;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.Profile;
import vanita.client.impl.modules.categories.client.AntiCheat;
import vanita.client.impl.modules.categories.combat.AutoExp;
import vanita.client.impl.modules.categories.combat.Penetrate;
import vanita.client.impl.modules.categories.misc.MultiTask;
import vanita.client.impl.modules.categories.render.LogoutSpots;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.GameTimer;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.InventoryActions;
import vanita.client.impl.util.player.RotationMath;
import vanita.client.impl.util.world.MiningMath;
import vanita.client.impl.util.world.StrictFaces;
import vanita.client.mixin.KeyMappingAccessor;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.IntToDoubleFunction;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Packet mining: START on the click, STOP once the client-side progress reaches Damage, with Fast and Instant rebreak,
 * a second block (ExtraBreak), tool swaps and the Grim decoy START. GrimV3 hands everything to {@link GrimSpeedmine}.
 */
@AutoService(Module.class)
public class Speedmine extends Module {
    public static Speedmine INSTANCE;

    /** Set while Speedmine itself (or AutoMine through {@link #mine}) starts a block, not the attack key. */
    static boolean automatedMiningStart;

    private static final double[] SAMPLE = {0.05, 0.95};

    public enum BlockFilter { Any, WhiteList, BlackList }

    public enum RebreakChoice { None, Fast, Instant }

    public enum AutoSwapChoice { None, Normal, Silent }

    public enum Value121Choice { Off, Tick, Slow }

    public enum ColorMode { Progress, Custom }

    public enum RenderMode {
        Plain, In, Out, InOut;

        /** The box drawn for {@code box} at {@code progress}. */
        public AABB bounds(AABB box, float progress) {
            if (this == Plain) return box;
            float p = Mth.clamp(progress, 0f, 1f);
            float scale = switch (this) {
                case In -> 1f - p;
                case InOut -> Math.abs(2f * p - 1f);
                default -> p;
            };
            Vec3 center = box.getCenter();
            double x = scale * box.getXsize() / 2.0;
            double y = scale * box.getYsize() / 2.0;
            double z = scale * box.getZsize() / 2.0;
            return new AABB(center.subtract(x, y, z), center.add(x, y, z));
        }
    }

    public record MineView(BlockPos pos, float progress01, int ticksLeft, boolean instant) {}

    // ---- Settings ----

    public final RegistryListSetting blocks = register(new RegistryListSetting("Blocks", "The blocks Mode filters.",
            () -> this.mode.get() != BlockFilter.Any, RegistryListSetting.Registry.BLOCKS,
            Set.of("minecraft:obsidian", "minecraft:ender_chest")));
    public final EnumSetting<BlockFilter> mode = enm("Mode", "Which blocks may be mined.", BlockFilter.Any);
    public final NumberSetting damage = num("Damage", "Progress at which the block is broken.", 0.6, 1.0, 1.0, 0.01);
    public final NumberSetting range = num("Range", "Mining reach.", 1.0, 6.0, 5.2, 0.1).withSuffix("m");
    public final BooleanSetting grim = bool("Grim", "Sends a second START far above the block.", false);
    public final BooleanSetting tpsSync = bool("TPSSync", "Scales the progress with the server's tick rate.", true);
    public final BooleanSetting noBreakDelay = bool("NoBreakDelay", "No wait between breaking one block and starting the next.", true);

    public final BooleanSetting extraBreak = bool("ExtraBreak", "Mines a second block alongside the first.", false);
    public final BooleanSetting sneakExtend = bool("SneakExtend", "While sneaking, the second block is the one behind the clicked one.", false).in(extraBreak);

    public final GroupSetting rebreakGroup = group("Rebreak");
    public final EnumSetting<RebreakChoice> rebreak = enm("Rebreak", "Breaks the block again when it comes back.", RebreakChoice.None).in(rebreakGroup);
    public final BooleanSetting async = bool("Async", "Keeps breaking while the block is missing on the client.",
            () -> this.rebreak.get() == RebreakChoice.Instant, false).in(rebreakGroup);
    public final NumberSetting instantDelay = num("InstantDelay", "Wait between instant rebreaks.",
            () -> this.rebreak.get() == RebreakChoice.Instant, 0.0, 2.0, 0.0, 0.05, null, null).withSuffix("s").in(rebreakGroup);
    public final BooleanSetting holdingBest = bool("HoldingBest", "Instant rebreak only with the best tool held.",
            () -> this.rebreak.get() == RebreakChoice.Instant, false).in(rebreakGroup);

    public final GroupSetting swapGroup = group("Swap");
    public final EnumSetting<AutoSwapChoice> autoSwap = enm("AutoSwap", "Switches to the best tool for the break.", AutoSwapChoice.None).in(swapGroup);
    public final BooleanSetting swapBack = bool("SwapBack", "Switches back once mining is over.",
            () -> this.autoSwap.get() == AutoSwapChoice.Normal, false).in(swapGroup);
    public final EnumSetting<Value121Choice> value121 = enm("1.21", "How the silent swap times the break.",
            () -> this.autoSwap.get() == AutoSwapChoice.Silent, Value121Choice.Off).in(swapGroup);
    public final BooleanSetting alternative = bool("Alternative", "Swaps the tool into the held slot instead of selecting it.",
            () -> this.autoSwap.get() == AutoSwapChoice.Silent, false).in(swapGroup);
    public final BooleanSetting swapReset = bool("SwapReset", "Restarts the block when the held slot changes.",
            () -> this.autoSwap.get() == AutoSwapChoice.Silent && this.alternative.get(), true).in(swapGroup);

    public final BooleanSetting rotate = bool("Rotate", "Looks at the block.", false);
    public final NumberSetting limit = num("Limit", "Progress from which it looks at the block.", 0.0, 1.0, 0.9, 0.05, null, "Off").in(rotate);

    public final BooleanSetting render = bool("Render", "Draws the progress.", true);
    public final NumberSetting lineWidth = num("LineWidth", "Outline width.", 0.0, 5.0, 1.0, 0.1).in(render);
    public final EnumSetting<RenderMode> renderMode = enm("RenderMode", "How the box grows.", RenderMode.Out).alias("IN_OUT", RenderMode.InOut).in(render);
    public final BooleanSetting air = bool("Air", "Keeps drawing the box while the block is gone.",
            () -> this.rebreak.get() == RebreakChoice.Instant, false).in(render);
    public final BooleanSetting fade = bool("Fade", "Fades the box out.", false).in(render);
    public final EnumSetting<ColorMode> colorMode = enm("ColorMode", "Box colours.", ColorMode.Progress).in(render);
    public final ColorSetting fill = color("Fill", "Fill colour.", () -> this.colorMode.get() == ColorMode.Custom,
            new Color(280861183, true), true).shade(Shade.NONE).in(render);
    public final ColorSetting outline = color("Outline", "Outline colour.", () -> this.colorMode.get() == ColorMode.Custom,
            new Color(-1044538881, true), true).shade(Shade.LIGHTER).in(render);

    public final BooleanSetting abort = bool("Abort", "Stops mining the current block.", () -> false, false).onChange(v -> {
        if (v && MC.level != null && MC.player != null) {
            reset();
            this.abort.set(false);
        }
    });

    // ---- State ----

    private volatile boolean swapPending;
    private volatile boolean restartPending;
    private volatile int serverSlot = -1;
    private float miningProgress;
    private float silentSwapProgress;
    private boolean waitingForRebreak;
    private boolean manualMining;
    private int bestToolSlot = -1;
    private int previousSelectedSlot = -1;
    private float lastExtraTickProgress;
    private SpeedmineExtraBreak.Target extraBreakTarget;
    protected BlockPos miningPos;
    protected BlockPos lastMiningPos;

    private final ArrayDeque<Boolean> pendingBreakPositions = new ArrayDeque<>();
    private final SpeedmineTimer startDestroyRetryTimer = new SpeedmineTimer();
    private final SpeedmineTimer retargetTimer = new SpeedmineTimer();
    private final SpeedmineTimer breakDelayTimer = new SpeedmineTimer();
    private final SpeedmineTimer itemSpawnTimer = new SpeedmineTimer();
    private final SpeedmineTimer crystalDelayTimer = new SpeedmineTimer();
    private final SpeedmineTimer extraBreakTimer = new SpeedmineTimer();
    private final SpeedmineTimer stalledBreakTimer = new SpeedmineTimer();
    private final SpeedmineRebreakTracker rebreakTracker = new SpeedmineRebreakTracker();
    private final SpeedmineExtraBreak.Tracker extraBreakTracker = new SpeedmineExtraBreak.Tracker();
    private final SpeedmineTasks tasks = new SpeedmineTasks();
    private final SpeedmineTickRate tickRate = new SpeedmineTickRate();
    private final SpeedmineRender renderer = new SpeedmineRender(this);

    public Speedmine() {
        super("Speedmine", "Mines blocks with packets", Category.PLAYER);
        INSTANCE = this;
        listen(PacketEvent.Send.class, this::onSend);
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(DisconnectEvent.class, e -> leaveWorld());
    }

    // ---- Static API ----

    /** GrimV3: GrimSpeedmine, when it is on. */
    private static GrimSpeedmine grimModule() {
        if (!AntiCheat.grimV3()) return null;
        GrimSpeedmine module = GrimSpeedmine.INSTANCE;
        return module != null && module.isEnabled() ? module : null;
    }

    public static boolean active() {
        if (AntiCheat.grimV3()) return grimModule() != null;
        Speedmine module = INSTANCE;
        return module != null && module.isEnabled();
    }

    /** MixinMultiPlayerGameMode: the attack key started {@code pos}; true cancels vanilla's start. */
    public static boolean click(BlockPos pos) {
        GrimSpeedmine g = grimModule();
        if (g != null) return g.request(pos, true);
        if (AntiCheat.grimV3()) return false;
        return active() && INSTANCE.startDestroy(pos);
    }

    public static boolean owns(BlockPos pos) {
        GrimSpeedmine g = grimModule();
        if (g != null) return g.core().owns(pos);
        if (AntiCheat.grimV3()) return false;
        return active() && INSTANCE.isMining(pos);
    }

    public static boolean swapping() {
        GrimSpeedmine g = grimModule();
        if (g != null) return HotbarSwap.pending() || g.core().holding();
        return HotbarSwap.pending() || (!AntiCheat.grimV3() && active() && INSTANCE.swapPending);
    }

    public static boolean secondaryDueSoon() {
        GrimSpeedmine g = grimModule();
        if (g != null) return g.core().secondPos() != null && g.core().secondProgress() >= 0.9f;
        if (AntiCheat.grimV3() || !active()) return false;
        SpeedmineExtraBreak.Target extra = INSTANCE.extraBreakTarget;
        return extra != null && !extra.pos().equals(INSTANCE.miningPos) && extra.clampedProgress() >= 0.9f;
    }

    public static float primaryThreshold() {
        if (grimModule() != null) return 1.0f;
        return !AntiCheat.grimV3() && active() ? INSTANCE.damage.getFloat() : 1.0f;
    }

    public static MineView primary() {
        GrimSpeedmine g = grimModule();
        if (g != null) {
            GrimMineCore core = g.core();
            if (core.primaryPos() == null) return null;
            return new MineView(core.primaryPos(), Mth.clamp(core.primaryProgress(), 0f, 1f), core.primaryTicksLeft(),
                    core.primaryBroken() && g.instant());
        }
        if (AntiCheat.grimV3() || !active() || INSTANCE.miningPos == null) return null;
        Speedmine m = INSTANCE;
        float damage = m.damage.getFloat();
        float progress = m.getMiningProgress();
        int ticksLeft = MiningMath.ticksToBreak((float) m.getTickBreakProgress(), damage - progress);
        // Armed: an instant rebreak breaks this block again the moment it is back.
        boolean instant = m.rebreak.get() == RebreakChoice.Instant && progress >= damage;
        return new MineView(m.miningPos, Mth.clamp(progress / damage, 0f, 1f), ticksLeft, instant);
    }

    public static MineView secondary() {
        GrimSpeedmine g = grimModule();
        if (g != null) {
            GrimMineCore core = g.core();
            if (core.secondPos() == null) return null;
            return new MineView(core.secondPos(), Mth.clamp(core.secondProgress(), 0f, 1f), core.secondTicksLeft(), false);
        }
        if (AntiCheat.grimV3() || !active()) return null;
        SpeedmineExtraBreak.Target extra = INSTANCE.extraBreakTarget;
        if (extra == null || extra.pos().equals(INSTANCE.miningPos)) return null;
        float progress = extra.clampedProgress();
        return new MineView(extra.pos(), progress, MiningMath.ticksToBreak(INSTANCE.lastExtraTickProgress, 1f - progress), false);
    }

    /** AutoMine and the like: starts {@code pos} as an automated start; true when Speedmine mines it. */
    public static boolean mine(BlockPos pos) {
        GrimSpeedmine g = grimModule();
        if (g != null) return g.request(pos, false);
        if (AntiCheat.grimV3() || !active()) return false;
        Speedmine m = INSTANCE;
        if (m.isMining(pos)) return true;
        automatedMiningStart = true;
        try {
            m.startDestroy(pos);
        } finally {
            automatedMiningStart = false;
        }
        return m.isMining(pos);
    }

    public static boolean inRange(BlockPos pos) {
        GrimSpeedmine g = grimModule();
        if (g != null) return g.inReach(pos);
        return !AntiCheat.grimV3() && active() && MC.player != null && INSTANCE.isInMiningRange(pos);
    }

    public static boolean doubles(boolean any) {
        GrimSpeedmine g = grimModule();
        if (g != null) return g.doubleBreak() || any;
        if (AntiCheat.grimV3()) return false;
        return active() && (INSTANCE.extraBreak.get() || any);
    }

    public static boolean rebreaks() {
        GrimSpeedmine g = grimModule();
        if (g != null) return g.instant();
        if (AntiCheat.grimV3()) return false;
        return active() && INSTANCE.rebreak.get() != RebreakChoice.None;
    }

    public static boolean manual() {
        GrimSpeedmine g = grimModule();
        if (g != null) {
            BlockPos pos = g.core().primaryPos();
            return g.core().primaryManual() && pos != null && MC.level != null && !MC.level.getBlockState(pos).isAir();
        }
        if (AntiCheat.grimV3() || !active()) return false;
        return INSTANCE.manualMining && INSTANCE.miningPos != null && MC.level != null && !MC.level.getBlockState(INSTANCE.miningPos).isAir();
    }

    public static boolean busy() {
        GrimSpeedmine g = grimModule();
        if (g != null) return g.core().busy();
        if (AntiCheat.grimV3() || !active()) return false;
        return INSTANCE.miningPos != null || INSTANCE.extraBreakTarget != null;
    }

    public static void cancel() {
        GrimSpeedmine g = grimModule();
        if (g != null) {
            g.core().cancel();
            return;
        }
        if (AntiCheat.grimV3() || !active()) return;
        INSTANCE.reset();
    }

    /** GrimV3 has no NoBreakDelay: GrimSpeedmine sends its own packets and vanilla's delay never runs on owned blocks. */
    public static boolean noBreakDelay() {
        if (AntiCheat.grimV3()) return false;
        return active() && INSTANCE.noBreakDelay.get();
    }

    /** The mining reach of whichever Speedmine the AntiCheat mode uses. */
    public static double range() {
        GrimSpeedmine g = GrimSpeedmine.INSTANCE;
        if (AntiCheat.grimV3() && g != null) return g.range();
        return INSTANCE == null ? 4.5 : INSTANCE.range.getDouble();
    }

    /** Whether the player can see the block, by the Speedmine of the AntiCheat mode (GrimV3: a Grim face exists). */
    public static boolean canSee(LocalPlayer player, BlockPos pos) {
        GrimSpeedmine g = GrimSpeedmine.INSTANCE;
        if (AntiCheat.grimV3() && g != null) return g.face(pos) != null;
        return INSTANCE != null && INSTANCE.canSeeBlock(player, pos);
    }

    /** Whether a broken block is broken again at once when replaced. */
    public static boolean instantRebreak() {
        GrimSpeedmine g = grimModule();
        if (g != null) return g.instant();
        return !AntiCheat.grimV3() && active() && INSTANCE.rebreak.get() == RebreakChoice.Instant;
    }

    // ---- Lifecycle ----

    /** NCP/Vanilla only: in GrimV3 GrimSpeedmine takes the name and the bind. */
    @Override
    public Profile getProfile() {
        return Profile.NORMAL;
    }

    @Override
    public void onEnable() {
        reset();
        lastMiningPos = null;
        swapPending = false;
        renderer.clear();
        tickRate.reset();
        if (MC.gameMode != null) serverSlot = ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$carriedIndex();
    }

    @Override
    public void onDisable() {
        reset();
        // Swaps waiting on a tick are put back now instead of being lost.
        tasks.drain();
        lastMiningPos = null;
        extraBreakTarget = null;
    }

    /** Disconnect or a new world: nothing carries over, queued swaps and restarts included. */
    private void leaveWorld() {
        reset();
        tasks.clear();
        swapPending = false;
        restartPending = false;
        lastMiningPos = null;
        extraBreakTarget = null;
    }

    @Override
    public String getInfo() {
        if (!canMine(miningPos)) return null;
        return "%.2f".formatted(Mth.clamp(getMiningProgress() / damage.getFloat(), 0f, 1f));
    }

    /** Aborts the block on the server and clears the progress. */
    public void reset() {
        if (miningPos != null && MC.player != null && MC.level != null && MC.getConnection() != null && MC.gameMode != null) {
            sendAbort(miningPos, selectDestroyFace(miningPos));
            MultiPlayerGameModeAccessor gameMode = (MultiPlayerGameModeAccessor) MC.gameMode;
            gameMode.vanita$setDestroying(false);
            gameMode.vanita$setDestroyProgress(0f);
        }
        miningPos = null;
        silentSwapProgress = miningProgress = 0f;
        bestToolSlot = -1;
        pendingBreakPositions.clear();
        retargetTimer.reset();
        rebreakTracker.reset();
    }

    // ---- Tick ----

    /** Range check, the mining step, the delayed tasks, then the progress for the next tick. */
    @Override
    public void onUpdate(UpdateEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || MC.getConnection() == null) return;
        if (miningPos != null && !isInMiningRange(miningPos)) {
            lastMiningPos = null;
            reset();
        }
        miningTick(player);
        tasks.run();
        float scale = tpsSync.get() ? tickRate.scale() : 1f;
        scale *= 1f / GameTimer.get();
        extraBreakTracker.prune();
        renderer.snapshot();
        updateExtraBreakProgress(player, scale);
        updateMiningProgress(player, scale);
    }

    private void miningTick(LocalPlayer player) {
        if (waitingForRebreak && canMine(miningPos) && hardness(miningPos) > 0f) {
            waitingForRebreak = false;
            miningProgress = 0f;
        }
        if (canMine(miningPos)) {
            bestToolSlot = bestToolSlot(miningPos, !alternative.get());
        } else if (rebreak.get() == RebreakChoice.None) {
            reset();
        }
        int toolSlot = bestToolSlot;
        if (swapPending) return;
        if (autoSwap.get() == AutoSwapChoice.None && itemSaverOn() && !ItemSaver.safe(player.getMainHandItem())) return;

        boolean canSwapTools = !(player.getHealth() + player.getAbsorptionAmount() <= 4f && player.getMainHandItem().is(Items.TOTEM_OF_UNDYING));
        SpeedmineExtraBreak.Target extra = extraBreakTarget;
        if (extra != null && !extra.pos().equals(miningPos) && extra.clampedProgress() >= 1f && !mainHandMultitask(player) && canSwapTools) {
            // A swap that cannot happen now sends nothing and is tried again next tick.
            finishExtraBreak(player, extra);
            return;
        }

        boolean lastBreakWasShulker = extraBreakTracker.lastBlock() instanceof ShulkerBoxBlock;
        boolean blockedByContainer = AntiCheat.twoBTwoT() && MC.gui.screen() instanceof AbstractContainerScreen;
        boolean canContinue = canMine(miningPos);
        if (async.get() && !blockedByContainer && !lastBreakWasShulker) canContinue = true;
        if (miningPos == null) canContinue = false;
        if (!canMine(miningPos) && playerAbove(miningPos)) canContinue = false;

        if (previousSelectedSlot != -1 && !canContinue && autoSwap.get() == AutoSwapChoice.Normal && swapBack.get()) {
            if (swapBlocked()) return;
            selectHotbar(previousSelectedSlot);
            previousSelectedSlot = -1;
            return;
        }
        if (restartForRebreak()) return;
        if (player.isSpectator() || player.isCreative() || !canContinue) return;

        Inventory inventory = player.getInventory();
        boolean holdingTool = toolSlot == inventory.getSelectedSlot();
        if (SpeedmineMath.rotates(limit.getFloat(), getMiningProgress(), damage.getFloat(),
                autoSwap.get() == AutoSwapChoice.None, holdingBest.get(), holdingTool)) {
            rotateToBlock(miningPos);
        }
        if (getMiningProgress() < damage.getFloat()) return;

        boolean alternativeAllowed = alternativeAllowed();
        float delay = instantDelay.getFloat();
        if (alternativeAllowed && AntiCheat.twoBTwoT()) delay = Math.max(delay, 0.1f);
        boolean instant = rebreak.get() == RebreakChoice.Instant;
        if (instant && !breakDelayTimer.hasElapsedSeconds(delay)) return;
        if (mainHandMultitask(player) && !alternativeAllowed) return;
        if (instant && !holdingTool && alternativeAllowed && !itemSpawnTimer.hasElapsed(150L)) return;
        if (!canBreakNearCrystal()) return;
        if (Penetrate.holds(miningPos)) return;

        int selectedSlot = inventory.getSelectedSlot();
        BlockState miningState = MC.level.getBlockState(miningPos);
        Direction face = selectDestroyFace(miningPos);
        boolean swappedTool = false;
        if (autoSwap.get() != AutoSwapChoice.None && toolSlot != -1 && inventory.getSelectedSlot() != toolSlot) {
            // Another module holds the hotbar, or the click may not go now: try again next tick.
            boolean click = autoSwap.get() == AutoSwapChoice.Silent && alternativeAllowed;
            if (swapBlocked() || (click && !clickReady(player))) return;
            if (autoSwap.get() == AutoSwapChoice.Silent && alternativeAllowed) {
                swapInto(toolSlot);
            } else {
                previousSelectedSlot = inventory.getSelectedSlot();
                selectHotbar(toolSlot);
            }
            swappedTool = true;
        }
        if (!swappedTool && selectedSlot != toolSlot && instant && holdingBest.get()) return;

        breakDelayTimer.reset();
        itemSpawnTimer.reset();
        if (canMine(miningPos) || async.get()) recordBreakAttempt(miningPos);
        if (canMine(miningPos) && sneakExtend.get() && player.isShiftKeyDown()) MC.gameMode.destroyBlock(miningPos);
        if (!AntiCheat.movementSync() && !instant) {
            MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(player.getX(), player.getY(), player.getZ(),
                    player.onGround(), player.horizontalCollision));
        }

        BlockPos broken = miningPos;
        rebreakTracker.start(miningPos);
        if (waitingForRebreak) sendAction(Action.START_DESTROY_BLOCK, miningPos, face);
        if (!miningState.isAir() && stalledBreakTimer.hasElapsedAndReset(200L)) playBreakEffects(miningPos);
        sendAction(Action.STOP_DESTROY_BLOCK, miningPos, face);
        if (rebreak.get() == RebreakChoice.Fast) {
            sendAbort(miningPos, face);
            sendAction(Action.STOP_DESTROY_BLOCK, miningPos, face);
            sendAction(Action.START_DESTROY_BLOCK, miningPos, face);
            miningPos = null;
        }

        if (autoSwap.get() == AutoSwapChoice.Silent && toolSlot != -1) {
            boolean needsExtraTick = silentSwapProgress < 0.425f;
            boolean restoreClick = alternativeAllowed && autoSwap.get() == AutoSwapChoice.Silent;
            Runnable restore = () -> swapBack(restoreClick, () -> {
                if (restoreClick) {
                    swapInto(toolSlot);
                } else if (selectedSlot != toolSlot || value121.get() == Value121Choice.Tick) {
                    selectHotbar(selectedSlot);
                }
            });
            if (needsExtraTick && value121.get() == Value121Choice.Tick && canMine(broken)) {
                swapPending = true;
                tasks.schedule(() -> {
                    sendAction(Action.STOP_DESTROY_BLOCK, broken, face);
                    if (MC.gameMode != null) MC.gameMode.destroyBlock(broken);
                    swapPending = false;
                    restore.run();
                }, 1);
            } else {
                restore.run();
            }
        }
        if (!instant) reset();
        if (!miningState.isAir()) Events.post(new MineEvent.Broken(broken, false, miningState));
    }

    /** ExtraBreak: the second block's progress is full; swap to its tool for the server's own tick and back. */
    private void finishExtraBreak(LocalPlayer player, SpeedmineExtraBreak.Target extra) {
        boolean inventorySwap = alternative.get() && !AntiCheat.twoBTwoT();
        int previousSlot = player.getInventory().getSelectedSlot();
        BlockPos pos = extra.pos();
        int extraToolSlot = bestToolSlot(pos, !inventorySwap);
        if (swapBlocked() || (inventorySwap && !clickReady(player))) return;
        swapPending = true;
        if (inventorySwap) swapInto(extraToolSlot);
        else sendSelectedSlot(extraToolSlot);
        swing();
        rotateToBlock(pos);
        recordBreakAttempt(pos);
        playBreakEffects(pos);
        extraBreakTimer.reset();
        Events.post(new MineEvent.Broken(pos, true));
        extraBreakTarget = null;
        tasks.schedule(() -> swapBack(inventorySwap, () -> {
            if (inventorySwap) {
                swapInto(extraToolSlot);
            } else {
                sendSelectedSlot(previousSlot);
                if (MC.player != null) MC.player.getInventory().setSelectedSlot(previousSlot);
            }
            swapPending = false;
        }), 2);
    }

    /** Another module holds the hotbar; Speedmine does not swap under it. */
    private boolean swapBlocked() {
        return HotbarSwap.pending() && !HotbarSwap.heldBy(this);
    }

    /** An inventory click (the Alternative swap) may go now, Grim's inventory rules included. */
    private static boolean clickReady(LocalPlayer player) {
        return InventoryActions.canClick(player, AntiCheat.grimInventory());
    }

    /**
     * Puts Speedmine's own swap back: now, or while another module holds the hotbar or the click may not go, on a
     * later tick with Speedmine's swaps held off meanwhile. While off (the disable drain) it runs at once.
     */
    private void swapBack(boolean click, Runnable action) {
        LocalPlayer player = MC.player;
        if (player != null && isEnabled() && (swapBlocked() || (click && !clickReady(player)))) {
            swapPending = true;
            tasks.schedule(() -> {
                swapPending = false;
                swapBack(click, action);
            }, 1);
            return;
        }
        action.run();
    }

    /** Instant: the block was put back (or never broke) and the delay passed; start it over next tick. */
    private boolean restartForRebreak() {
        if (rebreak.get() != RebreakChoice.Instant || autoSwap.get() == AutoSwapChoice.None) return false;
        rebreakTracker.validate(Speedmine::canMine, miningPos);
        boolean elapsed = rebreakTracker.delayElapsed(SpeedmineMath.rebreakDelayMs(latency(), tickRate.scale(), instantDelay.getFloat()));
        BlockPos target = miningPos;
        if (elapsed) {
            boolean wasManual = manualMining;
            renderer.remove(target);
            reset();
            restartPending = true;
            tasks.schedule(() -> {
                restartPending = false;
                if (!isEnabled() || MC.gameMode == null || target == null) return;
                MC.gameMode.startDestroyBlock(target, Direction.UP);
                manualMining = restartedManual(wasManual, target, miningPos, manualMining);
            }, 1);
        }
        return elapsed;
    }

    private void updateExtraBreakProgress(LocalPlayer player, float scale) {
        SpeedmineExtraBreak.Target extra = extraBreakTarget;
        if (extra == null) return;
        BlockPos pos = extra.pos();
        BlockState state = MC.level.getBlockState(pos);
        int slot = bestToolSlot(pos, !alternative.get());
        float progress = (float) (breakProgress(item(player, slot), state, player.onGround()) * scale);
        lastExtraTickProgress = progress;
        extra.addProgress(progress);
        if (!pos.equals(miningPos)) renderer.setProgress(pos, extra.clampedProgress());
        if (MC.level.isEmptyBlock(pos)) {
            extraBreakTarget = null;
            extraBreakTimer.reset();
        }
    }

    private void updateMiningProgress(LocalPlayer player, float scale) {
        if (restartPending) return;
        float damageValue = damage.getFloat();
        if (miningPos == null) {
            if (lastMiningPos != null && !player.isCreative() && canMine(lastMiningPos) && rebreak.get() == RebreakChoice.Fast) {
                miningPos = lastMiningPos;
            }
            return;
        }
        if (!canMine(miningPos)) {
            if (rebreak.get() == RebreakChoice.Instant && MC.level.getBlockState(miningPos).isAir() && air.get()) {
                renderer.setProgress(miningPos, miningProgress / damageValue);
            }
            if (rebreak.get() == RebreakChoice.Fast) {
                pendingBreakPositions.add(player.onGround());
                if (pendingBreakPositions.size() > 200) pendingBreakPositions.removeLast();
            }
            return;
        }
        BlockState state = MC.level.getBlockState(miningPos);
        int toolSlot = getMiningToolSlot();
        ItemStack tool = item(player, toolSlot);
        ItemStack unenchanted = new ItemStack(tool.getItem());
        if (toolSlot != player.getInventory().getSelectedSlot() && value121.get() == Value121Choice.Slow) tool = unenchanted;

        // Fast rebreak keeps the ticks the block was missing and replays them when it is back.
        boolean processedQueued = false;
        if (rebreak.get() == RebreakChoice.Fast) {
            while (!pendingBreakPositions.isEmpty()) {
                boolean queuedOnGround = pendingBreakPositions.poll();
                miningProgress += (float) (breakProgress(tool, state, queuedOnGround) * scale);
                processedQueued = true;
                renderer.setProgressTwice(miningPos, miningProgress / damageValue);
            }
        }
        if (processedQueued && state.is(Blocks.OBSIDIAN)) {
            miningProgress = Mth.clamp(miningProgress, 0f, 0.99f);
            renderer.setProgressTwice(miningPos, miningProgress / damageValue);
            return;
        }
        silentSwapProgress += (float) (breakProgress(unenchanted, state, player.onGround()) * scale);
        miningProgress += (float) (breakProgress(tool, state, player.onGround()) * scale);
        renderer.setProgress(miningPos, miningProgress / damageValue);
    }

    // ---- Start ----

    /** The attack key (or an automated start) on {@code requested}; true cancels vanilla's own start. */
    private boolean startDestroy(BlockPos requested) {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null || MC.getConnection() == null) return false;
        if (!isBlockAllowed(requested)) {
            lastMiningPos = null;
            reset();
            return !canMine(requested);
        }
        if (player.isSpectator() || player.isCreative()) return false;

        if (!startDestroyRetryTimer.hasElapsed(100L) && !automatedMiningStart) {
            if (requested.equals(miningPos)) startDestroyRetryTimer.reset();
            return true;
        }
        if (extraBreak.get() && sneakExtend.get() && sneakPhysicallyDown()) {
            if (!canReplaceExtra(extraBreakTarget, requested)) return true;
            if (extraBreakTarget == null) {
                Vec3 eye = player.getEyePosition();
                Vec3 center = Vec3.atCenterOf(requested);
                float[] rotation = RotationMath.rotation(eye.x, eye.y, eye.z, center.x, center.y, center.z);
                BlockPos extended = BlockPos.containing(center.add(Vec3.directionFromRotation(rotation[1], rotation[0])));
                if (isBlockAllowed(extended)) requested = extended;
            }
        }
        if (!canMine(requested) && !automatedMiningStart) return true;
        if (extraBreak.get() && extraBreakTarget != null && requested.equals(extraBreakTarget.pos())) return true;
        if (breakDelayActive()) {
            if (!canMine(miningPos)) reset();
            return true;
        }
        if (!isInMiningRange(requested)) return true;
        startDestroyRetryTimer.reset();

        boolean changedTarget = false;
        if (miningPos != null && !miningPos.equals(requested)) {
            renderer.remove(miningPos);
            reset();
            changedTarget = true;
        }
        if (!changedTarget && miningPos != null && miningPos.equals(requested)) {
            if (retargetTimer.hasElapsed(100L)) {
                renderer.remove(miningPos);
                lastMiningPos = null;
                reset();
            }
            return true;
        }
        if (alternative.get() && autoSwap.get() == AutoSwapChoice.Silent && swapReset.get() && AutoExp.silentRunning()) {
            reset();
            return true;
        }

        // The tool swap of an instant break cannot happen now: take nothing, the click retries next tick.
        InstantBreak planned = evaluateInstantBreak(requested);
        boolean plannedClick = alternative.get() && autoSwap.get() == AutoSwapChoice.Silent;
        int heldSlot = player.getInventory().getSelectedSlot();
        if (planned.can() && (plannedClick || heldSlot != planned.toolSlot())
                && (swapBlocked() || (plannedClick && !clickReady(player)))) {
            startDestroyRetryTimer.clear();
            return true;
        }

        manualMining = !automatedMiningStart;
        miningPos = lastMiningPos = requested;
        Direction face = selectDestroyFace(miningPos);
        swing();
        InstantBreak instantBreak = evaluateInstantBreak(miningPos);
        int toolSlot = instantBreak.toolSlot();
        int selectedSlot = player.getInventory().getSelectedSlot();
        float hardness = hardness(miningPos);
        BlockState state = MC.level.getBlockState(miningPos);
        if (autoSwap.get() == AutoSwapChoice.Normal) {
            toolSlot = bestToolSlot(miningPos, true);
            if (toolSlot != selectedSlot && swapBack.get()) previousSelectedSlot = selectedSlot;
        }
        if (instantBreak.can()) {
            if (alternative.get() && autoSwap.get() == AutoSwapChoice.Silent) swapInto(toolSlot);
            else if (selectedSlot != instantBreak.toolSlot()) selectHotbar(toolSlot);
        }

        // ExtraBreak sends START and STOP now; the server finishes the block itself and its progress is kept apart.
        if (extraBreak.get() && !instantBreak.oneTick()) {
            sendAction(Action.START_DESTROY_BLOCK, miningPos, face);
            sendGrimStart(miningPos, face);
            sendAction(Action.STOP_DESTROY_BLOCK, miningPos, face);
            breakDelayTimer.reset();
            if (extraBreakTarget == null) extraBreakTarget = new SpeedmineExtraBreak.Target(miningPos);
        } else {
            sendAction(Action.START_DESTROY_BLOCK, miningPos, face);
            sendGrimStart(miningPos, face);
            if (instantBreak.can() && !instantBreak.oneTick()) {
                sendAction(Action.STOP_DESTROY_BLOCK, miningPos, face);
                breakDelayTimer.reset();
            }
        }

        if (instantBreak.can() && toolSlot != -1) {
            if (autoSwap.get() == AutoSwapChoice.Silent) {
                int swappedSlot = toolSlot;
                boolean click = alternative.get();
                swapBack(click, () -> {
                    if (click) swapInto(swappedSlot);
                    else if (selectedSlot != swappedSlot) selectHotbar(selectedSlot);
                });
            }
            BlockPos broken = miningPos;
            MC.gameMode.destroyBlock(broken);
            recordBreakAttempt(broken);
            startDestroyRetryTimer.clear();
            extraBreakTarget = null;
            if (rebreak.get() == RebreakChoice.Instant && hardness == 0f) waitingForRebreak = true;
            Events.post(new MineEvent.Broken(broken, false, state));
            if (rebreak.get() == RebreakChoice.None) miningPos = null;
        }
        retargetTimer.reset();
        return true;
    }

    /**
     * A restart (instant rebreak, SwapReset) of the same block keeps whether the player or a module started it;
     * anything else keeps what the start set.
     */
    static boolean restartedManual(boolean wasManual, BlockPos target, BlockPos miningPos, boolean nowManual) {
        return target.equals(miningPos) ? wasManual : nowManual;
    }

    private record InstantBreak(boolean can, int toolSlot, boolean oneTick) {}

    private InstantBreak evaluateInstantBreak(BlockPos pos) {
        LocalPlayer player = MC.player;
        int best = bestToolSlot(pos, !alternative.get());
        int selected = player.getInventory().getSelectedSlot();
        double progress = breakProgress(item(player, best), MC.level.getBlockState(pos), player.onGround());
        boolean holdingBest = best == selected;
        if (autoSwap.get() == AutoSwapChoice.None && !holdingBest) return new InstantBreak(false, -1, false);
        if (autoSwap.get() == AutoSwapChoice.Silent && value121.get() != Value121Choice.Off && !holdingBest) {
            return new InstantBreak(false, -1, false);
        }
        if (progress < damage.getFloat()) return new InstantBreak(false, -1, false);
        return new InstantBreak(true, best, progress >= 1.0);
    }

    // ---- Packets ----

    private void onSend(PacketEvent.Send event) {
        if (!(event.packet() instanceof ServerboundSetCarriedItemPacket packet)) return;
        int slot = packet.getSlot();
        if (slot == serverSlot) return;
        serverSlot = slot;
        if (MC.isSameThread()) onSelectedSlotChange();
        else MC.execute(this::onSelectedSlotChange);
    }

    /** Alternative silent swap with SwapReset: a new held slot restarts the block a tick later. */
    private void onSelectedSlotChange() {
        if (!alternative.get() || autoSwap.get() != AutoSwapChoice.Silent || !swapReset.get()) return;
        restartPending = true;
        if (canMine(miningPos)) renderer.setProgressTwice(miningPos, 0f);
        silentSwapProgress = 0f;
        miningProgress = 0f;
        tasks.schedule(() -> {
            restartPending = false;
            BlockPos target = miningPos;
            if (!isEnabled() || target == null || MC.player == null) return;
            swing();
            if (canMine(target)) {
                boolean wasManual = manualMining;
                automatedMiningStart = true;
                try {
                    reset();
                    startDestroy(target);
                } finally {
                    automatedMiningStart = false;
                }
                manualMining = restartedManual(wasManual, target, miningPos, manualMining);
            } else if (rebreak.get() == RebreakChoice.Fast) {
                sendAction(Action.START_DESTROY_BLOCK, target, selectDestroyFace(target));
                pendingBreakPositions.clear();
            }
        }, 1);
    }

    /** Netty thread: anything touching the world or the module state goes to the client thread. */
    private void onReceive(PacketEvent.Receive event) {
        switch (event.packet()) {
            case ClientboundSetTimePacket ignored -> tickRate.onTimePacket(System.currentTimeMillis());
            case ClientboundRespawnPacket ignored -> MC.execute(this::leaveWorld);
            case ClientboundBlockUpdatePacket update -> {
                if (update.getBlockState().isAir()) {
                    BlockPos pos = update.getPos().immutable();
                    MC.execute(() -> rebreakTracker.onAir(pos));
                }
            }
            case ClientboundSectionBlocksUpdatePacket section -> {
                List<BlockPos> air = new ArrayList<>();
                section.runUpdates((pos, state) -> {
                    if (state.isAir()) air.add(pos.immutable());
                });
                if (!air.isEmpty()) MC.execute(() -> air.forEach(rebreakTracker::onAir));
            }
            case ClientboundAddEntityPacket add -> {
                Vec3 at = new Vec3(add.getX(), add.getY(), add.getZ());
                boolean item = add.getType() == EntityTypes.ITEM;
                MC.execute(() -> {
                    rebreakTracker.onEntity(at);
                    if (item) onItemSpawn(at);
                });
            }
            case ClientboundSetHeldSlotPacket held -> serverSlot = held.slot();
            default -> {
            }
        }
    }

    /** Instant: the block's drop appeared in it, so the break went through. */
    private void onItemSpawn(Vec3 at) {
        if (miningPos == null || rebreak.get() != RebreakChoice.Instant) return;
        if (!new AABB(miningPos).contains(at)) return;
        if (async.get()) crystalDelayTimer.reset();
        if (alternative.get()) itemSpawnTimer.clear();
    }

    /** START and STOP go out with the next block-change sequence number, as vanilla's own do. */
    private static void sendAction(Action action, BlockPos pos, Direction face) {
        if (MC.gameMode == null || MC.level == null) return;
        ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$startPrediction(MC.level,
                sequence -> new ServerboundPlayerActionPacket(action, pos, face, sequence));
    }

    private static void sendAbort(BlockPos pos, Direction face) {
        if (MC.getConnection() != null) MC.getConnection().send(new ServerboundPlayerActionPacket(Action.ABORT_DESTROY_BLOCK, pos, face, 0));
    }

    /** Grim: a second START 1420 blocks above the block. */
    private void sendGrimStart(BlockPos pos, Direction face) {
        if (grim.get()) sendAction(Action.START_DESTROY_BLOCK, pos.above(1420), face);
    }

    /** The held slot on the server only; the client keeps its own. */
    private static void sendSelectedSlot(int slot) {
        if (slot >= 0 && slot < Inventory.SELECTION_SIZE && MC.getConnection() != null) {
            MC.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
        }
    }

    /** Swaps {@code slot} with the held slot through the inventory (a hotbar swap click). */
    private static void swapInto(int slot) {
        LocalPlayer player = MC.player;
        if (slot < 0 || player == null || MC.gameMode == null) return;
        int menuSlot = slot < Inventory.SELECTION_SIZE ? slot + 36 : slot;
        MC.gameMode.handleContainerInput(player.containerMenu.containerId, menuSlot, player.getInventory().getSelectedSlot(),
                ContainerInput.SWAP, player);
    }

    private static void selectHotbar(int slot) {
        LocalPlayer player = MC.player;
        if (player == null || slot < 0 || slot >= Inventory.SELECTION_SIZE) return;
        player.getInventory().setSelectedSlot(slot);
        if (MC.gameMode != null) ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$syncSlot();
    }

    /** The local swing; no swing packet goes out for mining. */
    private static void swing() {
        LocalPlayer player = MC.player;
        if (player != null) player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
    }

    // ---- Rotation ----

    private void rotateToBlock(BlockPos pos) {
        LocalPlayer player = MC.player;
        if (!rotate.get() || player == null || !canMine(pos)) return;
        Vec3 eye = player.getEyePosition();
        Vec3 target = visiblePoint(player, eye, pos);
        if (target == null) target = Vec3.atCenterOf(pos);
        float[] rotation = RotationMath.rotation(eye.x, eye.y, eye.z, target.x, target.y, target.z);
        AimArbiter.request(this, AimArbiter.SPEEDMINE, rotation[0], rotation[1]);
    }

    /** The first of the eight corner points (5 % in from each side) the eye sees. */
    private static Vec3 visiblePoint(LocalPlayer player, Vec3 eye, BlockPos pos) {
        for (double x : SAMPLE) {
            for (double y : SAMPLE) {
                for (double z : SAMPLE) {
                    Vec3 point = new Vec3(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
                    BlockHitResult hit = player.level().clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                    if (hit.getType() == HitResult.Type.MISS || hit.getLocation().equals(point) || hit.getBlockPos().equals(pos)) return point;
                }
            }
        }
        return null;
    }

    // ---- Checks ----

    public boolean isMining(BlockPos pos) {
        if (pos == null) return false;
        return pos.equals(miningPos) || (extraBreakTarget != null && pos.equals(extraBreakTarget.pos()));
    }

    private boolean isBlockAllowed(BlockPos pos) {
        if (!canMine(pos)) return false;
        Block block = MC.level.getBlockState(pos).getBlock();
        return switch (mode.get()) {
            case Any -> true;
            case WhiteList -> blocks.contains(block);
            case BlackList -> !blocks.contains(block);
        };
    }

    /** A block that can be mined: there, not air or a fluid, with a shape, and breakable unless in creative. */
    static boolean canMine(BlockPos pos) {
        if (pos == null || MC.level == null || MC.player == null) return false;
        BlockState state = MC.level.getBlockState(pos);
        if (!MC.player.isCreative() && state.getDestroySpeed(MC.level, pos) < 0f) return false;
        if (state.isAir() || state.is(Blocks.WATER) || state.is(Blocks.LAVA)) return false;
        return state.getShape(MC.level, pos) != Shapes.empty();
    }

    private static float hardness(BlockPos pos) {
        return MC.level.getBlockState(pos).getDestroySpeed(MC.level, pos);
    }

    /** Eye to centre without movement sync; with it, the nearest body point to the block's box. */
    private boolean isInMiningRange(BlockPos pos) {
        LocalPlayer player = MC.player;
        if (player == null || pos == null) return false;
        double reach = range.getFloat();
        if (!AntiCheat.movementSync()) return player.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) <= reach;
        double scale = player.getAttributeValue(Attributes.SCALE);
        return SpeedmineMath.bodyDistance(player.position(), scale, new AABB(pos)) <= reach;
    }

    public boolean canSeeBlock(LocalPlayer player, BlockPos pos) {
        if (player == null || player.level() == null) return false;
        Vec3 eye = player.getEyePosition();
        ClipContext ctx = new ClipContext(eye, Vec3.atCenterOf(pos), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player);
        BlockHitResult hit = player.level().clip(ctx);
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    private boolean breakDelayActive() {
        return !noBreakDelay.get() && !breakDelayTimer.hasElapsed(250L);
    }

    private boolean canReplaceExtra(SpeedmineExtraBreak.Target candidate, BlockPos pos) {
        if (!extraBreakTimer.hasElapsed(200L)) return false;
        if (candidate == null) return true;
        return !candidate.pos().equals(pos) && isBlockAllowed(candidate.pos()) && !swapPending;
    }

    /** Obsidian (or air) with a player standing over it waits for the crystal delay unless a crystal is on it. */
    private boolean canBreakNearCrystal() {
        BlockState state = MC.level.getBlockState(miningPos);
        if (!state.is(Blocks.OBSIDIAN) && !state.isAir()) return true;
        AABB box = new AABB(miningPos);
        for (Entity entity : MC.level.entitiesForRendering()) {
            if (entity instanceof EndCrystal && entity.getBoundingBox().inflate(0.0, 0.25, 0.0).intersects(box)) return true;
        }
        return !playerAbove(miningPos) || crystalDelayTimer.hasElapsed((long) (1000f / tickRate.scale()));
    }

    /** Another player (or a logout spot) stands on or right next to the block, above it. */
    private boolean playerAbove(BlockPos pos) {
        if (pos == null) return true;
        AABB box = new AABB(pos);
        for (Player other : MC.level.players()) {
            if (other == MC.player) continue;
            if (other.getBoundingBox().expandTowards(0.0, 1.0, 0.0).inflate(1.0, 0.0, 1.0).intersects(box) && pos.getY() - other.getBlockY() > 0) {
                return true;
            }
        }
        for (AABB spot : LogoutSpots.spotBoxes()) {
            if (spot.expandTowards(0.0, 1.0, 0.0).inflate(1.0, 0.0, 1.0).intersects(box) && pos.getY() - Mth.floor(spot.minY) > 0) return true;
        }
        return false;
    }

    private boolean mainHandMultitask(LocalPlayer player) {
        return MultiTask.shouldPause(this) && player.getUsedItemHand() == InteractionHand.MAIN_HAND;
    }

    private boolean alternativeAllowed() {
        if (AntiCheat.twoBTwoT() && !MultiTask.itemUseRestricted() && !MultiTask.usingOrRecent(150L)) return false;
        return alternative.get();
    }

    private void recordBreakAttempt(BlockPos pos) {
        if (canMine(pos)) crystalDelayTimer.reset();
        BlockState state = MC.level.getBlockState(pos);
        extraBreakTracker.track(pos, state.isAir() ? null : state.getBlock());
    }

    private static void playBreakEffects(BlockPos pos) {
        if (!MC.level.getFluidState(pos).isEmpty()) return;
        BlockState state = MC.level.getBlockState(pos);
        if (!state.isAir()) {
            SoundType sound = state.getSoundType();
            MC.level.playLocalSound(pos, sound.getBreakSound(), SoundSource.BLOCKS, (sound.getVolume() + 1f) / 2f, sound.getPitch() * 0.8f, false);
        }
        MC.level.addDestroyBlockEffect(pos, state);
    }

    /** The sneak key as the keyboard or mouse has it, not as the game does. */
    private static boolean sneakPhysicallyDown() {
        InputConstants.Key bound = ((KeyMappingAccessor) MC.options.keyShift).vanita$key();
        if (bound.getType() == InputConstants.Type.MOUSE) {
            return bound.getValue() >= 1 && (SDLMouse.SDL_GetMouseState(null, null) & (1 << (bound.getValue() - 1))) != 0;
        }
        return bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() != -1 && InputConstants.isKeyDown(bound.getValue());
    }

    /** The first face left by the AntiCheat's strict direction rules, UP when none is. */
    private static Direction selectDestroyFace(BlockPos pos) {
        LocalPlayer player = MC.player;
        StrictFaces.Mode mode = AntiCheat.strict();
        List<Direction> faces = SpeedmineMath.strictFaces(pos, player.getEyePosition(), player.position(),
                player.getAttributeValue(Attributes.SCALE), mode, direction -> {
                    BlockState state = MC.level.getBlockState(pos.relative(direction));
                    return !state.canBeReplaced() && state.isSolidRender();
                }, MC.level.getMinY() + MC.level.getHeight());
        return faces.isEmpty() ? Direction.UP : faces.getFirst();
    }

    private static int latency() {
        LocalPlayer player = MC.player;
        if (player == null || MC.getConnection() == null) return 0;
        PlayerInfo info = MC.getConnection().getPlayerInfo(player.getUUID());
        return info == null ? 0 : info.getLatency();
    }

    // ---- Tools and progress ----

    public float getMiningProgress() {
        return Mth.clamp(miningProgress, 0f, 1f);
    }

    private int getMiningToolSlot() {
        return bestToolSlot < 0 ? MC.player.getInventory().getSelectedSlot() : bestToolSlot;
    }

    public double getTickBreakProgress() {
        if (miningPos == null || MC.player == null || MC.level == null) return 0.0;
        return breakProgress(item(MC.player, getMiningToolSlot()), MC.level.getBlockState(miningPos), MC.player.onGround()) * tickRate.scale();
    }

    private static ItemStack item(LocalPlayer player, int slot) {
        return slot < 0 ? ItemStack.EMPTY : player.getInventory().getItem(slot);
    }

    private static boolean itemSaverOn() {
        ItemSaver module = Manager.MODULE.get(ItemSaver.class);
        return module != null && module.isEnabled();
    }

    /** The slot of the fastest tool for the block, the hotbar's or with {@code inventory} the main inventory's too. */
    static int bestToolSlot(BlockPos pos, boolean inventory) {
        LocalPlayer player = MC.player;
        if (pos == null || player == null || MC.level == null) return -1;
        BlockState state = MC.level.getBlockState(pos);
        Inventory inv = player.getInventory();
        boolean saver = itemSaverOn();
        boolean creative = player.isCreative();
        return fastestSlot(i -> {
            ItemStack stack = inv.getItem(i);
            if (saver && !ItemSaver.safe(stack)) return Double.NEGATIVE_INFINITY;
            if (creative && stack.is(ItemTags.SWORDS)) return Double.NEGATIVE_INFINITY;
            return stack.getDestroySpeed(state);
        }, inv.getSelectedSlot(), inventory);
    }

    /** The fastest slot; the selected one wins a tie. Package-private for the tests. */
    static int fastestSlot(IntToDoubleFunction speed, int selected, boolean inventory) {
        int bestSlot = -1;
        double best = -1.0;
        int end = inventory ? Inventory.INVENTORY_SIZE : Inventory.SELECTION_SIZE;
        for (int slot = 0; slot < end; slot++) {
            double s = speed.applyAsDouble(slot);
            if (s > best || (s == best && slot == selected)) {
                best = s;
                bestSlot = slot;
            }
        }
        return bestSlot;
    }

    /** Progress per tick of {@code stack} on {@code state}, as the player is now. */
    static double breakProgress(ItemStack stack, BlockState state, boolean onGround) {
        LocalPlayer player = MC.player;
        if (player == null) return 0.0;
        float hardness = state.getDestroySpeed(null, null);
        int haste = MobEffectUtil.hasDigSpeed(player) ? MobEffectUtil.getDigSpeedAmplification(player) : -1;
        MobEffectInstance fatigue = player.getEffect(MobEffects.MINING_FATIGUE);
        boolean water = player.isEyeInFluid(FluidTags.WATER) && !hasAquaAffinity(player.getItemBySlot(EquipmentSlot.HEAD));
        boolean wrongTool = state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state);
        return SpeedmineMath.breakProgress(hardness, stack.getDestroySpeed(state), MiningMath.efficiency(stack), haste,
                fatigue == null ? -1 : fatigue.getAmplifier(), water, onGround, wrongTool);
    }

    private static boolean hasAquaAffinity(ItemStack helmet) {
        for (Holder<Enchantment> holder : helmet.getEnchantments().keySet()) {
            if (holder.is(Enchantments.AQUA_AFFINITY)) return true;
        }
        return false;
    }

    // ---- Render ----

    /** {fill, outline} ARGB for a box at {@code progress}. */
    int[] boxColors(float progress) {
        Color fillColor = fill.get();
        Color outlineColor = outline.get();
        if (colorMode.get() == ColorMode.Custom) return new int[]{fillColor.getRGB(), outlineColor.getRGB()};
        float[] rgb = SpeedmineMath.progressRgb(progress);
        return new int[]{
                new Color(rgb[0], rgb[1], rgb[2], fillColor.getAlpha() / 255f).getRGB(),
                new Color(rgb[0], rgb[1], rgb[2], outlineColor.getAlpha() / 255f).getRGB()};
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (!render.get() || MC.level == null || MC.gameMode == null) return;
        if (MC.gameMode.getPlayerMode() == GameType.SURVIVAL) renderer.render(event);
    }
}
