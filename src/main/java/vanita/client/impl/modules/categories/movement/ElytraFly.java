package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.InputEvent;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.TickPostEvent;
import vanita.client.impl.event.events.UseItemEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.combat.AutoMace;
import vanita.client.impl.modules.categories.misc.MiddleClick;
import vanita.client.impl.management.Manager;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.BaritoneBridge;
import vanita.client.impl.util.player.GameTimer;
import vanita.client.impl.util.player.MoveUtil;
import vanita.client.mixin.LivingEntityAccessor;
import vanita.client.mixin.MinecraftAccessor;

import java.util.ArrayDeque;
import java.util.Queue;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's ElytraFly. Control: you fly where the keys point at Speed, jump and sneak climb and sink (Vertical), Glide
 * sinks you. Boost: vanilla gliding with a push along your yaw each tick, capped at Limit; AutoBoost dives and climbs
 * between MinY and MinY + Add. Packet: you glide at Speed while the client stands, sending START_FALL_FLYING every
 * tick. Strict: a flat glide that ramps from Start to StrictSpeed and redeploys after the server stops it. Bounce:
 * you run along the ground holding forward and jump with the elytra open, pitch locked; Compensate holds packets back
 * while airborne. GrimDurability (Boost, Bounce) keeps the elytra in the inventory and puts it on only to deploy.
 * Glide: the chestplate stays on and the elytra goes on only for an instant to reopen it, each time the server says
 * it closed; the client glides with vanilla physics in between, rockets give the speed and the keys the pitch.
 */
@AutoService(Module.class)
public class ElytraFly extends Module {
    public enum Mode { Control, Boost, Packet, Strict, Bounce, Glide }
    public enum Takeoff { None, Plain, Strict }
    public enum Vertical { None, Plain, Manual, Strict }

    private static ElytraFly instance;
    /** Inside travel, a firework's tick or {@link #reallyFlying}: isFallFlying answers truthfully. */
    private static int bypass;

    public final EnumSetting<Mode> mode = enm("Mode", "How you fly", Mode.Control);
    public final EnumSetting<Takeoff> takeoff = enm("Takeoff", "Opens the elytra by itself when you jump in the air; Strict slows the game while it opens", () -> mode.get() != Mode.Packet, Takeoff.Plain);
    public final BooleanSetting factorize = bool("Factorize", "Boost: pushes only while you look down", () -> is(Mode.Boost), false);
    public final BooleanSetting always = bool("Always", "Boost: pushes without holding forward", () -> is(Mode.Boost), false);
    public final BooleanSetting ncpBoost = bool("NCPBoost", "Boost: pushes on NCP's timing while climbing", () -> is(Mode.Boost), false);
    public final NumberSetting minBoost = num("MinBoost", "Boost: the push per tick", () -> is(Mode.Boost), 0, 5, 1.5, 0.1, null, null);
    public final NumberSetting limit = num("Limit", "Boost: top speed", () -> is(Mode.Boost), 20, 500, 500, 5, null, "Unlimited").withSuffix("km/h");
    public final BooleanSetting autoJump = bool("AutoJump", "Boost: holds jump while flying", () -> is(Mode.Boost), false);
    public final BooleanSetting inLava = bool("InLava", "Boost: a softer push in lava", () -> is(Mode.Boost), true);
    public final NumberSetting lavaSpeed = num("LavaSpeed", "Boost: the push in lava", () -> is(Mode.Boost) && inLava.get(), 0, 2, 1, 0.1, null, null);
    public final BooleanSetting autoBoost = bool("AutoBoost", "Boost: dives and climbs on its own to keep speed", () -> is(Mode.Boost), false);
    public final NumberSetting minY = num("MinY", "AutoBoost: climbs below this height", () -> is(Mode.Boost) && autoBoost.get(), 0, 500, 100, 1, null, null);
    public final NumberSetting add = num("Add", "AutoBoost: dives this far above MinY", () -> is(Mode.Boost) && autoBoost.get(), 15, 50, 20, 1, null, null);
    public final NumberSetting boostPitch = num("BoostPitch", "AutoBoost: the steepest dive and climb", () -> is(Mode.Boost) && autoBoost.get(), 0, 90, 40, 1, null, null);
    public final NumberSetting speed = num("Speed", "Control and Packet: flying speed", () -> is(Mode.Control) || is(Mode.Packet), 0.1, 10, 1.6, 0.1, null, null);
    public final EnumSetting<Vertical> vertical = enm("Vertical", "Control: what jump does; Manual glides up with vanilla physics", () -> is(Mode.Control), Vertical.None);
    public final NumberSetting vSpeed = num("VSpeed", "Control: climbing (Plain) and sinking speed", () -> is(Mode.Control), 0, 15, 0.6, 0.1, null, null);
    public final NumberSetting vPitch = num("VPitch", "Control Strict: the climbing angle", () -> is(Mode.Control) && vertical.get() == Vertical.Strict, 0, 90, 45, 1, null, null);
    public final BooleanSetting antiKick = bool("AntiKick", "Control: dips a hair every few ticks", () -> is(Mode.Control), true);
    public final NumberSetting glide = num("Glide", "Control and Packet: sinking speed", () -> is(Mode.Control) || is(Mode.Packet), 0, 5, 0, 0.01, null, null);
    public final BooleanSetting spoofPitch = bool("SpoofPitch", "Control: the server sees this pitch while you fly", () -> is(Mode.Control), false);
    public final NumberSetting pitch = num("Pitch", "SpoofPitch: the pitch sent", () -> is(Mode.Control) && spoofPitch.get(), -90, 90, 0.5, 0.5, null, null);
    public final BooleanSetting antiAfk = bool("AntiAfk", "Packet: circles a little while you stand still", () -> is(Mode.Packet), true);
    public final BooleanSetting verticalPacket = bool("VerticalPacket", "Packet: jump falls back to gliding to climb", () -> is(Mode.Packet), false);
    public final BooleanSetting accelerate = bool("Accelerate", "Control and Packet: speeds up over time", () -> is(Mode.Control) || is(Mode.Packet), false);
    public final NumberSetting verAccelMin = num("VerAccelMin", "Accelerate: starting vertical speed", () -> is(Mode.Control) && accelerate.get(), 0, 5, 1, 0.1, null, null);
    public final NumberSetting accelMin = num("AccelMin", "Accelerate: starting speed", () -> (is(Mode.Control) || is(Mode.Packet)) && accelerate.get(), 0, 5, 1, 0.1, null, null);
    public final NumberSetting accelTime = num("AccelTime", "Accelerate: time to full speed", () -> (is(Mode.Control) || is(Mode.Packet)) && accelerate.get(), 0.1, 10, 1, 0.1, null, null).withSuffix("s");
    public final NumberSetting start = num("Start", "Strict: speed right after deploying", () -> is(Mode.Strict), 0, 3, 1.8, 0.1, null, null);
    public final NumberSetting strictSpeed = num("StrictSpeed", "Strict: speed after half a second", () -> is(Mode.Strict), 0.1, 3, 1.8, 0.1, null, null);
    public final NumberSetting deployTime = num("DeployTime", "Strict: time between deploy attempts", () -> is(Mode.Strict), 50, 1000, 400, 10, null, null).withSuffix("ms");
    public final BooleanSetting pitchLock = bool("PitchLock", "Bounce: flies at a fixed pitch", () -> is(Mode.Bounce), false);
    public final BooleanSetting silent = bool("Silent", "PitchLock: only the server and the physics see the pitch", () -> is(Mode.Bounce) && pitchLock.get(), true);
    public final NumberSetting bouncePitch = num("BouncePitch", "PitchLock: the pitch", () -> is(Mode.Bounce) && pitchLock.get(), -90, 90, 90, 0.5, null, null);
    public final BooleanSetting compensate = bool("Compensate", "Bounce: holds packets back while airborne", () -> is(Mode.Bounce), true);
    public final BooleanSetting infDurability = bool("InfDurability", "Bounce: re-equips the elytra each tick so it does not wear", () -> is(Mode.Bounce) && !grimActive(), false);
    public final BooleanSetting muteElytra = bool("MuteElytra", "Silences the wind of flying", false);
    public final BooleanSetting grimDurability = bool("GrimDurability", "Boost and Bounce: wears the elytra only while deploying", () -> is(Mode.Boost) || is(Mode.Bounce), false);
    public final NumberSetting reopenTimeout = num("ReopenTimeout", "Glide: ticks to reopen anyway when the server's close never comes; 0 waits for it", () -> is(Mode.Glide), 0, 60, 40, 1, null, null);
    public final BooleanSetting autoRocket = bool("AutoRocket", "Glide: fires a rocket in the swap whenever none carries you", () -> is(Mode.Glide), true);
    public final NumberSetting rocketDelay = num("RocketDelay", "Glide: least ticks between two rockets", () -> is(Mode.Glide) && autoRocket.get(), 1, 40, 4, 1, null, null);
    public final NumberSetting flyPitch = num("FlyPitch", "Glide: the pitch the glide flies at; jump climbs at -45 and sneak dives at 45", () -> is(Mode.Glide), -90, 90, 0, 1, null, null);

    /** Last deploy attempt (sendStartFallFlying). */
    private long lastDeploy;
    /** Grim swap: last deferred rocket. */
    private long lastRocket;
    /** A rocket was released or spawned near you; the swap waits 200 ms. */
    private long lastRelease;
    /** Last time an elytra was in the inventory. */
    private long elytraSeen;
    private boolean rocketPending;
    private boolean usingRocket;
    private boolean timerSet;
    private int groundTicks;

    // Control
    private Vec3 climbMotion = Vec3.ZERO;
    private int climbTicks;
    private long accelStart;
    private long vAccelStart;
    // Boost
    private long lastFlying;
    private boolean diving;
    private float boostPitchNow;
    private boolean ncpSkip;
    // Packet
    private long lastStill;
    // Strict
    private long strictStart;
    private boolean wasFlying;
    private boolean redeploy;
    private boolean moved;
    // Bounce
    private final Queue<Packet<?>> held = new ArrayDeque<>();
    private int compensateTicks;
    private boolean swapNow;
    private boolean flushing;
    private static long recastAt;
    // Glide
    private boolean gliding;
    private boolean glideCheck;
    /** Ticks since the last START_FALL_FLYING, and in the air in a row. */
    private int sinceStart = 2;
    private int airTicks;
    /** The server's metadata said the glide closed (set on the main thread, after the ping that came before it). */
    private boolean serverClosed;
    private static boolean recastFlying;

    public ElytraFly() {
        super("ElytraFly", "Turns you into a block game boeing", Category.MOVEMENT);
        instance = this;
        listen(MoveEvent.class, this::onMove);
        listen(MotionEvent.class, e -> {
            if (e.pre()) onMotion();
        });
        listen(PacketEvent.Send.class, this::onSend);
        listen(PacketEvent.Receive.class, this::onReceive);
        listen(TickPostEvent.class, e -> onTickPost());
        listen(UseItemEvent.class, this::onUseItem);
        listen(InputEvent.class, this::onInput);
    }

    private boolean is(Mode value) {
        return mode.get() == value;
    }

    private boolean grimActive() {
        return grimDurability.get() && (is(Mode.Boost) || is(Mode.Bounce));
    }

    @Override
    public void onEnable() {
        LocalPlayer player = MC.player;
        long now = System.currentTimeMillis();
        accelStart = vAccelStart = lastStill = strictStart = now;
        diving = true;
        boostPitchNow = boostPitch.getFloat();
        redeploy = moved = false;
        compensateTicks = 0;
        gliding = serverClosed = false;
        sinceStart = 2;
        airTicks = 0;
        if (player != null && is(Mode.Strict) && player.isFallFlying() && !player.onGround()) {
            wasFlying = true;
            player.stopFallFlying();
        }
    }

    @Override
    public void onDisable() {
        setTimer(1f);
        LocalPlayer player = MC.player;
        if (player == null) {
            held.clear();
            return;
        }
        if (is(Mode.Bounce)) {
            MC.options.keyJump.setDown(false);
            player.setSprinting(false);
            compensateTicks = 0;
            flush();
        }
        if (grimActive() && !player.isShiftKeyDown()) {
            sendShift(player, true);
            sendShift(player, false);
        }
    }

    // ---------------------------------------------------------------- shared

    public static ElytraFly active() {
        ElytraFly module = instance;
        return module != null && module.isEnabled() && MC.player != null && !AutoMace.engaged() ? module : null;
    }

    public boolean wearing() {
        return MC.player != null && MC.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA);
    }

    /** The elytra's hotbar slot (0-8), else its inventory slot (9-35), else -1. */
    private static int findElytra(LocalPlayer player) {
        for (int i = 0; i < 9; i++) if (player.getInventory().getItem(i).is(Items.ELYTRA)) return i;
        for (int i = 9; i < 36; i++) if (player.getInventory().getItem(i).is(Items.ELYTRA)) return i;
        return -1;
    }

    /** isFallFlying with ElytraFly's and Fireworks' answers left out. */
    public static boolean reallyFlying(LocalPlayer player) {
        bypass++;
        try {
            return player.isFallFlying();
        } finally {
            bypass--;
        }
    }

    public static void beginBypass() {
        bypass++;
    }

    public static void endBypass() {
        bypass--;
    }

    private boolean pathing() {
        ObstaclePasser passer = Manager.MODULE.get(ObstaclePasser.class);
        return BaritoneBridge.isPathing() || (passer != null && passer.isEnabled() && passer.pathing());
    }

    /** Packet mode is carrying you: the client stands while the server glides. */
    public boolean packetFlying() {
        LocalPlayer player = MC.player;
        if (player == null || player.input == null || !isEnabled() || !is(Mode.Packet)) return false;
        return !(verticalPacket.get() && player.input.keyPresses.jump()) && !player.onGround() && wearing();
    }

    /** GrimDurability: the elytra stays in the inventory, so the client must not think it glides. */
    public boolean swapping() {
        LocalPlayer player = MC.player;
        if (player == null || bypass > 0 || !isEnabled() || !grimActive() || BaritoneBridge.isPathing()) return false;
        long now = System.currentTimeMillis();
        if (findElytra(player) != -1) elytraSeen = now;
        return now - elytraSeen < 150 || wearing();
    }

    /** MixinLivingEntity, isFallFlying HEAD: Glide keeps the client gliding between the swaps that reopen the elytra. */
    public static boolean glides() {
        ElytraFly module = active();
        return module != null && module.glideOn(MC.player);
    }

    /**
     * Called from isFallFlying: nothing here may ask isFallFlying again (ViaFabricPlus's onClimbable does, which
     * recursed into a StackOverflowError). The ladder check stays in glideTick, and a re-entry answers false.
     */
    private boolean glideOn(LocalPlayer player) {
        if (glideCheck || !is(Mode.Glide) || !gliding) return false;
        glideCheck = true;
        try {
            return !player.onGround() && !player.isInWater() && !player.isPassenger() && !wearing() && !pathing();
        } finally {
            glideCheck = false;
        }
    }

    /** Glide's pitch: jump climbs, sneak dives, else FlyPitch. */
    private float glidePitch(LocalPlayer player) {
        boolean jump = player.input.keyPresses.jump();
        boolean shift = player.input.keyPresses.shift();
        if (jump && !shift) return -45f;
        if (shift && !jump) return 45f;
        return flyPitch.getFloat();
    }

    /** MixinLivingEntity, isFallFlying HEAD: false while ElytraFly hides the glide. */
    public static boolean hidesFlying() {
        ElytraFly module = active();
        return module != null && (module.packetFlying() || module.swapping());
    }

    /** MixinEntity, getPose HEAD. */
    public static boolean standing() {
        return hidesFlying();
    }

    /** MixinElytraOnPlayerSoundInstance. */
    public static boolean muted() {
        ElytraFly module = active();
        return module != null && module.muteElytra.get();
    }

    /** MixinSoundManager: the armor sound of the GrimDurability swap. */
    public static boolean mutesEquip() {
        ElytraFly module = active();
        return module != null && module.swapping();
    }

    private boolean usingBlocked() {
        NoSlow noSlow = Manager.MODULE.get(NoSlow.class);
        return MC.player.isUsingItem() && !(noSlow != null && noSlow.isEnabled() && noSlow.items.get());
    }

    private boolean manualVertical() {
        LocalPlayer player = MC.player;
        Input keys = player.input.keyPresses;
        return (keys.jump() || keys.shift()) && vertical.get() == Vertical.Manual && player.isFallFlying() && wearing();
    }

    private boolean canStart(LocalPlayer player) {
        return !pathing() && !player.getAbilities().flying && !player.isPassenger() && !player.onClimbable() && wearing()
                && !player.isInWater() && !player.hasEffect(MobEffects.LEVITATION) && player.input.keyPresses.jump();
    }

    private static void sendStart(LocalPlayer player) {
        player.connection.send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
    }

    private static void sendShift(LocalPlayer player, boolean shift) {
        Input keys = player.input.keyPresses;
        player.connection.send(new ServerboundPlayerInputPacket(new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), shift, keys.sprint())));
    }

    private void click(LocalPlayer player, int slot, int button, ContainerInput type) {
        MC.gameMode.handleContainerInput(player.inventoryMenu.containerId, slot, button, type, player);
    }

    /** Only touches GameTimer while ElytraFly owns it. */
    private void setTimer(float value) {
        if (value == 1f && !timerSet) return;
        GameTimer.set(value);
        timerSet = value != 1f;
    }

    /** MixinLocalPlayer, aiStep before the elytra check: jumping in the air opens the elytra. */
    public static void beforeElytraCheck() {
        ElytraFly module = active();
        if (module == null || !module.wearing()) return;
        LocalPlayer player = MC.player;
        boolean jump = player.input.keyPresses.jump();
        if (jump && (!module.is(Mode.Packet) || module.verticalPacket.get())) module.deploy(player);
        else module.setTimer(1f);
    }

    private void deploy(LocalPlayer player) {
        if (!wearing() || player.isFallFlying() || player.onGround() || takeoff.get() == Takeoff.None) {
            setTimer(1f);
            return;
        }
        if (takeoff.get() == Takeoff.Strict) setTimer(0.1f);
        long delay = is(Mode.Strict) ? deployTime.getLong() : 100;
        if (System.currentTimeMillis() - lastDeploy >= delay) {
            player.startFallFlying();
            sendStart(player);
            lastDeploy = System.currentTimeMillis();
        }
    }

    /** MixinLivingEntity, isFallFlying TAIL. Bounce: the server's stop is answered with a new start at once. */
    public static boolean recast(boolean flying) {
        ElytraFly module = active();
        if (module == null) return flying;
        if (module.swapping()) return false;
        long now = System.currentTimeMillis();
        if (now - recastAt < 12) return flying;
        recastAt = now;
        if (!module.is(Mode.Bounce)) return flying;
        boolean result = flying;
        if (recastFlying && !flying) {
            result = module.tryStart(MC.player);
            if (result) sendStart(MC.player);
        }
        recastFlying = flying;
        return result;
    }

    private boolean tryStart(LocalPlayer player) {
        if (grimDurability.get() || !canStart(player)) return false;
        player.startFallFlying();
        return true;
    }

    /** MixinLivingEntity, travel: the pitch the glide physics use, or NaN for the real one. */
    public static float physicsPitch() {
        ElytraFly module = active();
        if (module == null) return Float.NaN;
        LocalPlayer player = MC.player;
        if (module.is(Mode.Bounce) && module.pitchLock.get() && module.bounceWearing() && !module.pathing() && !module.usingBlocked()) {
            return module.bouncePitch.getFloat();
        }
        if (module.is(Mode.Boost) && module.autoBoost.get() && player.isFallFlying()) return module.boostPitchNow;
        if (module.is(Mode.Glide) && module.glideOn(player)) return module.glidePitch(player);
        return Float.NaN;
    }

    // ---------------------------------------------------------------- events

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null) return;
        if (AutoMace.engaged()) {
            // AutoMace has the elytra: packets Bounce held go out now.
            if (!held.isEmpty()) flush();
            return;
        }
        groundTicks = player.onGround() ? groundTicks + 1 : 0;
        switch (mode.get()) {
            case Control -> {
                long now = System.currentTimeMillis();
                if (!player.isFallFlying() || !(player.input.keyPresses.jump() || player.input.keyPresses.shift())) vAccelStart = now;
            }
            case Strict -> strictTick(player);
            case Bounce -> bounceTick(player);
            default -> {}
        }
    }

    private void onMove(MoveEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || AutoMace.engaged()) return;
        switch (mode.get()) {
            case Control -> controlMove(player, event);
            case Boost -> boostMove(event);
            case Packet -> packetMove(player, event);
            case Strict -> strictMove(player, event);
            default -> {}
        }
    }

    /** The packet's rotation: MotionEvent PRE feeds AimArbiter. */
    private void onMotion() {
        LocalPlayer player = MC.player;
        if (player == null || AutoMace.engaged()) return;
        switch (mode.get()) {
            case Control -> controlMotion(player);
            case Boost -> {
                if (autoBoost.get() && reallyFlying(player)) AimArbiter.request(this, AimArbiter.MOVEMENT, player.getYRot(), boostPitchNow);
            }
            case Strict -> strictMotion(player);
            case Glide -> {
                glideReopen(player);
                if (glideOn(player)) AimArbiter.request(this, AimArbiter.MOVEMENT, player.getYRot(), glidePitch(player));
            }
            case Bounce -> {
                if (!usingBlocked() && bounceWearing() && !pathing() && pitchLock.get() && silent.get()) {
                    AimArbiter.request(this, AimArbiter.MOVEMENT, player.getYRot(), bouncePitch.getFloat());
                }
            }
            default -> {}
        }
    }

    private void onSend(PacketEvent.Send event) {
        LocalPlayer player = MC.player;
        if (flushing || player == null) return;
        if (event.packet() instanceof ServerboundPlayerActionPacket action && action.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
            lastRelease = System.currentTimeMillis();
        }
        if (!is(Mode.Bounce) || event.isCancelled() || pathing() || AutoMace.engaged()) return;
        if (!compensate.get() || !player.isFallFlying() || !bounceWearing() || usingBlocked()) return;
        if (event.packet() instanceof ServerboundPlayerCommandPacket || event.packet() instanceof ServerboundPongPacket) return;
        held.add(event.packet());
        event.setCancelled(true);
    }

    private void onReceive(PacketEvent.Receive event) {
        Packet<?> packet = event.packet();
        if (packet instanceof ClientboundAddEntityPacket spawn && spawn.getType() == EntityTypes.FIREWORK_ROCKET) {
            Vec3 at = new Vec3(spawn.getX(), spawn.getY(), spawn.getZ());
            MC.execute(() -> {
                if (MC.player != null && at.distanceToSqr(MC.player.position()) <= 100) lastRelease = System.currentTimeMillis();
            });
        }
        if (is(Mode.Glide) && packet instanceof ClientboundSetEntityDataPacket data && MC.player != null && data.id() == MC.player.getId()) {
            for (SynchedEntityData.DataValue<?> value : data.packedItems()) {
                // Queued after the packets before it, so the ping Grim sent with it is answered first.
                if (closesGlide(value.id(), value.value())) MC.execute(() -> serverClosed = true);
            }
        }
        switch (mode.get()) {
            case Control -> {
                if (packet instanceof ClientboundTeleportEntityPacket) accelStart = System.currentTimeMillis();
            }
            case Boost -> {
                if (packet instanceof ClientboundSetHealthPacket health) {
                    MC.execute(() -> {
                        LocalPlayer player = MC.player;
                        if (player != null && health.getHealth() + health.getSaturation() < player.getHealth() + player.getAbsorptionAmount()) {
                            diving = true;
                            boostPitchNow = boostPitch.getFloat();
                        }
                    });
                }
            }
            case Strict -> {
                if (packet instanceof ClientboundTeleportEntityPacket) {
                    MC.execute(() -> {
                        LocalPlayer player = MC.player;
                        if (player != null && player.isFallFlying() && !player.onGround()) {
                            strictStart = System.currentTimeMillis();
                            player.stopFallFlying();
                        }
                    });
                }
            }
            case Bounce -> {
                if (packet instanceof ClientboundPlayerCombatKillPacket || packet instanceof ClientboundTeleportEntityPacket) MC.execute(this::flush);
            }
            default -> {}
        }
    }

    /** GrimDurability: a rocket waits for the tick's swap, when the elytra is on. */
    private void onUseItem(UseItemEvent event) {
        if (usingRocket || !(swapping() || glideOn(MC.player))) return;
        if (MC.player.getItemInHand(event.hand()).is(Items.FIREWORK_ROCKET)) {
            rocketPending = true;
            event.setCancelled(true);
        }
    }

    private void onInput(InputEvent event) {
        LocalPlayer player = MC.player;
        if (player == null || pathing() || AutoMace.engaged()) return;
        switch (mode.get()) {
            case Control -> {
                if (manualVertical()) {
                    event.forward(true);
                    event.jump(true);
                }
            }
            case Boost -> {
                if (autoJump.get() && player.isFallFlying()) event.jump(true);
            }
            case Bounce -> {
                if (bounceWearing() && reallyFlying(player) && !usingBlocked()) {
                    event.forward(true);
                    event.jump(true);
                    player.setSprinting(true);
                }
            }
            default -> {}
        }
    }

    private void onTickPost() {
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null || AutoMace.engaged()) return;
        // Glide counts every tick, also the ones a rocket's release holds back below.
        if (is(Mode.Glide)) glideCount(player);
        if (System.currentTimeMillis() - lastRelease < 200) return;
        ObstaclePasser passer = Manager.MODULE.get(ObstaclePasser.class);
        if (passer != null && passer.isEnabled() && passer.pathing()) return;
        if (swapping()) grimSwap(player);
        if (is(Mode.Glide)) glideTick(player);
        switch (mode.get()) {
            case Boost -> boostTickPost(player);
            case Bounce -> bounceTickPost(player);
            default -> {}
        }
    }

    /** The elytra goes on, opens, takes a held-back rocket, and goes back where it was. */
    private void grimSwap(LocalPlayer player) {
        if (wearing()) {
            click(player, 6, 0, ContainerInput.PICKUP);
            click(player, 6, 0, ContainerInput.PICKUP);
            return;
        }
        int slot = findElytra(player);
        if (slot == -1) return;
        boolean inventory = slot >= 9;
        int hotbar = inventory ? 0 : slot;
        if (inventory) click(player, slot, 0, ContainerInput.SWAP);
        click(player, 6, hotbar, ContainerInput.SWAP);
        sendStart(player);
        player.startFallFlying();
        if (rocketPending && System.currentTimeMillis() - lastRocket >= 150) {
            lastRocket = System.currentTimeMillis();
            usingRocket = true;
            try {
                MiddleClick middleClick = Manager.MODULE.get(MiddleClick.class);
                // Glide takes the rocket from anywhere in the inventory, as MiddleClick does.
                if (middleClick != null && (middleClick.isEnabled() || is(Mode.Glide))) middleClick.useRocket(player);
                else ((MinecraftAccessor) MC).vanita$startUseItem();
            } finally {
                usingRocket = false;
            }
            rocketPending = false;
            lastRelease = System.currentTimeMillis();
        }
        click(player, 6, hotbar, ContainerInput.SWAP);
        if (inventory) click(player, slot, 0, ContainerInput.SWAP);
    }

    // ---------------------------------------------------------------- Glide

    /**
     * Glide, after the movement packet: keeps the counters and starts it on a jump in the air, so the next movement is
     * the first that glides on both sides. Grim drops a start on the ground or right after it (ElytraF and its
     * onGround || lastOnGround), so the air must have lasted two ticks.
     */
    private void glideTick(LocalPlayer player) {
        if (gliding || glideBlocked(player) || !player.input.keyPresses.jump() || airTicks < 2 || sinceStart < 2) return;
        glideOpen(player);
    }

    private void glideCount(LocalPlayer player) {
        sinceStart++;
        airTicks = player.onGround() ? 0 : airTicks + 1;
        if (glideBlocked(player)) gliding = serverClosed = false;
    }

    /**
     * Glide, before the movement packet: reopens once the server closed it. Grim keeps you gliding from the start
     * until the metadata that clears the flag (its ping answered); a start before that is ElytraA, two in a row
     * ElytraC. Reopened here, the movement that follows glides for Grim as it did for the client.
     */
    private void glideReopen(LocalPlayer player) {
        if (!gliding || glideBlocked(player)) return;
        if (reopens(serverClosed, sinceStart, reopenTimeout.getInt())) glideOpen(player);
    }

    /** Glide reopens after a close from the server, or after the timeout, never two ticks in a row. */
    static boolean reopens(boolean serverClosed, int sinceStart, int timeout) {
        return sinceStart >= 2 && (serverClosed || timeout > 0 && sinceStart >= timeout);
    }

    /** The shared flags (entity data 0) without the gliding bit: the server stopped the glide. */
    static boolean closesGlide(int index, Object value) {
        return index == 0 && value instanceof Byte flags && (flags & 0x80) == 0;
    }

    private boolean glideBlocked(LocalPlayer player) {
        return wearing() || player.onGround() || player.isInWater() || player.isPassenger() || player.onClimbable()
                || player.getAbilities().flying || player.hasEffect(MobEffects.LEVITATION) || findElytra(player) == -1 || pathing();
    }

    /** The elytra goes on, the start goes out with a rocket AutoRocket wants, and the chestplate goes back (grimSwap). */
    private void glideOpen(LocalPlayer player) {
        if (autoRocket.get() && gliding && System.currentTimeMillis() - lastRocket >= rocketDelay.getLong() * 50L && !rocketCarrying()) {
            rocketPending = true;
        }
        grimSwap(player);
        gliding = true;
        serverClosed = false;
        sinceStart = 0;
    }

    private static boolean rocketCarrying() {
        Fireworks fireworks = Manager.MODULE.get(Fireworks.class);
        return fireworks != null && fireworks.rocketActive();
    }

    // ---------------------------------------------------------------- Control

    private void controlMove(LocalPlayer player, MoveEvent event) {
        if (pathing()) return;
        if (!player.isFallFlying() || manualVertical()) {
            accelStart = System.currentTimeMillis();
            return;
        }
        if (!rocketReady(player) || !wearing()) return;
        if (!MoveUtil.moving(player)) accelStart = System.currentTimeMillis();
        double vertSpeed = vSpeed.getDouble();
        double flySpeed;
        if (accelerate.get()) {
            flySpeed = MoveUtil.accelerated(speed.getDouble(), accelMin.getDouble(), accelTime.getDouble(), accelStart);
            vertSpeed = MoveUtil.accelerated(vertSpeed, verAccelMin.getDouble(), accelTime.getDouble(), vAccelStart);
        } else {
            flySpeed = speed.getDouble();
        }
        flySpeed += Fireworks.boostFactor(false);
        boolean jump = player.input.keyPresses.jump();
        if (climbTicks == 0) {
            if (jump && vertical.get() == Vertical.Strict && flySpeed >= 2) flySpeed = 2;
            double[] motion = horizontal(player, event, flySpeed);
            player.setDeltaMovement(motion[0], player.getDeltaMovement().y, motion[1]);
            climbMotion = player.getDeltaMovement();
            if (antiKick.get() && player.tickCount % 4 == 0) {
                event.setY(event.movement().y - 1.0E-4);
                player.setDeltaMovement(player.getDeltaMovement().add(0, -1.0E-4, 0));
            }
        }
        if (jump && player.isFallFlying()) {
            if (vertical.get() == Vertical.Strict) climbTicks++;
            if (vertical.get() == Vertical.Plain) {
                event.setY(vertSpeed);
                setDeltaY(player, vertSpeed);
            } else if (vertical.get() == Vertical.Strict && MoveUtil.moving(player)) {
                strictClimb(player);
            }
            return;
        }
        climbTicks = 0;
        if (player.input.keyPresses.shift()) {
            event.setY(-vertSpeed);
            setDeltaY(player, -vertSpeed);
            return;
        }
        event.setY(0);
        setDeltaY(player, 0);
        if (player.verticalCollision || glide.getDouble() == 0) return;
        player.setDeltaMovement(player.getDeltaMovement().add(0, -glide.getDouble(), 0));
        event.setY(player.getDeltaMovement().y);
    }

    /** Control Strict: vanilla's glide physics, as if you looked VPitch up. */
    private void strictClimb(LocalPlayer player) {
        float climbPitch = -vPitch.getFloat();
        double radians = Math.toRadians(climbPitch);
        Vec3 look = Vec3.directionFromRotation(climbPitch, player.getYRot());
        double horizontal = Math.hypot(climbMotion.x, climbMotion.z);
        double lookHorizontal = Math.hypot(look.x, look.z);
        double cos = Math.cos(radians);
        Vec3 next = climbMotion.add(0, 0.08 * (-1 + cos * cos * Math.min(1, look.length() / 0.4) * 0.75), 0);
        if (radians < 0 && lookHorizontal > 0) {
            double lift = horizontal * -Math.sin(radians) * 0.04;
            next = next.add(-look.x * lift / lookHorizontal, lift * 3.2, -look.z * lift / lookHorizontal);
        }
        player.setDeltaMovement(next.multiply(0.99, 0.98, 0.99));
        climbMotion = player.getDeltaMovement();
    }

    private void controlMotion(LocalPlayer player) {
        if (!player.isFallFlying() || manualVertical() || !rocketReady(player) || !wearing() || pathing()) return;
        boolean moving = MoveUtil.moving(player);
        if (player.input.keyPresses.jump()) {
            AimArbiter.request(this, AimArbiter.MOVEMENT, player.getYRot(), moving ? -45 : -90);
            return;
        }
        if (!moving) return;
        float sentPitch = player.getXRot();
        if (spoofPitch.get()) sentPitch = pitch.getFloat();
        if (climbTicks > 0) sentPitch = -vPitch.getFloat();
        double[] direction = MoveUtil.strafe(player, 1);
        float yaw = (float) (Math.toDegrees(Math.atan2(direction[1], direction[0])) - 90);
        AimArbiter.request(this, AimArbiter.MOVEMENT, yaw, sentPitch);
    }

    /** Fireworks AutoLaunch with a rocket on its way: Control waits for it. */
    private static boolean rocketReady(LocalPlayer player) {
        Fireworks fireworks = Manager.MODULE.get(Fireworks.class);
        if (fireworks != null && fireworks.isEnabled() && fireworks.autoLaunch.get() && player.isFallFlying() && player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)
                && System.currentTimeMillis() - fireworks.lastLaunch() >= 500) {
            return fireworks.rocketActive();
        }
        return true;
    }

    // ---------------------------------------------------------------- Boost

    private boolean ncpInitial() {
        return ncpBoost.get() && MC.player.getFallFlyingTicks() <= 5;
    }

    private void boostMove(MoveEvent event) {
        double cap = limit.getDouble();
        boolean initial = ncpInitial();
        if (cap > 200 && initial) cap = 200;
        if (limit.getDouble() < 500 || initial) {
            Vec3 movement = event.movement();
            if (Math.hypot(movement.x, movement.z) * 20 * 3.6 <= cap) return;
            Vec3 capped = movement.normalize().scale(cap / 3.6 / 20);
            event.setHorizontal(capped.x, capped.z);
        }
    }

    private void boostTickPost(LocalPlayer player) {
        ncpSkip = false;
        if (player.isInWater()) return;
        boolean takeoffNow = player.input.keyPresses.jump();
        if (takeoff.get() == Takeoff.Strict) takeoffNow = !player.onGround() && player.getDeltaMovement().y < 0.1;
        else setTimer(1f);
        if (player.isFallFlying()) lastFlying = System.currentTimeMillis();
        if ((takeoffNow || System.currentTimeMillis() - lastFlying < 1500) && !player.isFallFlying() && !player.onGround() && wearing()) {
            sendStart(player);
            player.startFallFlying();
        }
        if (!reallyFlying(player)) return;
        if (autoBoost.get()) oscillate(player);
        float yaw = (float) Math.toRadians(player.getYRot());
        float push = minBoost.getFloat() * 0.1f;
        if (ncpInitial()) push = 3f;
        ncpTiming(player);
        if (ncpSkip) return;
        if (inLava.get() && player.isInLava()) push = 0.2f * lavaSpeed.getFloat();
        // Mio's decompiled condition reads inverted (a push while W is not held); the sensible one is kept here.
        boolean forward = factorize.get() ? player.getXRot() > 0 : MC.options.keyUp.isDown() || always.get();
        if (forward) player.addDeltaMovement(new Vec3(Mth.sin(yaw) * -push, 0, Mth.cos(yaw) * push));
        else if (MC.options.keyDown.isDown()) player.addDeltaMovement(new Vec3(Mth.sin(yaw) * push, 0, Mth.cos(yaw) * -push));
    }

    /** NCPBoost: while climbing, pushes only on the ticks NCP lets through, looking level then. */
    private void ncpTiming(LocalPlayer player) {
        if (player.getXRot() >= 0 || !ncpBoost.get()) return;
        int ticks = player.getFallFlyingTicks();
        if (ticks % 6 > 2 || (ticks >= 1 && ticks < 10)) ncpSkip = true;
        else AimArbiter.request(this, AimArbiter.MOVEMENT, player.getYRot(), 0);
    }

    private void oscillate(LocalPlayer player) {
        float steepest = boostPitch.getFloat();
        if (player.getY() >= minY.getInt() + add.getInt()) diving = true;
        if (player.getY() <= minY.getInt() && diving) diving = false;
        boostPitchNow += diving ? 4 : -4;
        boostPitchNow = Mth.clamp(boostPitchNow, -steepest, Math.max(steepest, player.getXRot()));
    }

    // ---------------------------------------------------------------- Packet

    private void packetMove(LocalPlayer player, MoveEvent event) {
        if (!packetFlying()) return;
        long now = System.currentTimeMillis();
        if (!MoveUtil.moving(player)) accelStart = now;
        double flySpeed = accelerate.get() ? MoveUtil.accelerated(speed.getDouble(), accelMin.getDouble(), accelTime.getDouble(), accelStart) : speed.getDouble();
        double[] motion = horizontal(player, event, flySpeed);
        double y = -glide.getDouble();
        if (player.input.keyPresses.shift()) y = -0.5;
        player.setDeltaMovement(motion[0], y, motion[1]);
        event.setY(y);
        sendStart(player);
        Vec3 movement = event.movement();
        if (antiAfk.get() && movement.x == 0 && movement.z == 0 && now - lastStill >= 2500) {
            double angle = Math.toRadians(player.tickCount % 360);
            event.setHorizontal(Math.sin(angle) * 0.03, Math.cos(angle) * 0.03);
        } else if (MoveUtil.moving(player)) {
            lastStill = now;
        }
    }

    // ---------------------------------------------------------------- Strict

    private void strictTick(LocalPlayer player) {
        if (player.onGround()) wasFlying = false;
        else if (player.isFallFlying()) wasFlying = true;
        boolean takeoffNow = player.input.keyPresses.jump();
        if (takeoff.get() == Takeoff.Strict) takeoffNow = !player.onGround() && player.getDeltaMovement().y < 0.1;
        else setTimer(1f);
        if (takeoffNow || redeploy) {
            deploy(player);
            redeploy = !player.isFallFlying();
        }
    }

    private void strictMove(LocalPlayer player, MoveEvent event) {
        if (!player.isFallFlying() && wasFlying && !player.horizontalCollision && player.getDeltaMovement().y < 0) redeploy = true;
        if (!player.isFallFlying()) return;
        if (!MoveUtil.moving(player)) strictStart = System.currentTimeMillis();
        float ramp = Mth.clamp((System.currentTimeMillis() - strictStart) / 500f, 0, 1);
        double[] motion = horizontal(player, event, Mth.lerp(ramp, start.getFloat(), strictSpeed.getFloat()));
        player.setDeltaMovement(motion[0], 0, motion[1]);
        event.setY(0);
    }

    /** Jitters the rotation until you move with the elytra open; then looks 5 up while sinking. */
    private void strictMotion(LocalPlayer player) {
        boolean jitter = false;
        if (wearing() && !player.onGround()) {
            if (!player.isFallFlying()) {
                jitter = true;
                moved = false;
            } else if (!moved) {
                if (MoveUtil.moving(player)) moved = true;
                else jitter = true;
            }
        }
        float offset = jitter ? (player.tickCount % 2 == 0 ? -2 : 2) : 0;
        float yaw = player.getYRot() + offset;
        float sentPitch = player.getXRot() + offset;
        boolean sink = player.isFallFlying() && !player.onGround() && player.getDeltaMovement().y < 0.1 && MoveUtil.moving(player);
        if (sink) sentPitch = -5;
        if (jitter || sink) AimArbiter.request(this, AimArbiter.MOVEMENT, yaw, sentPitch);
    }

    // ---------------------------------------------------------------- Bounce

    private boolean bounceWearing() {
        return wearing() || swapNow;
    }

    private void bounceTick(LocalPlayer player) {
        LivingEntityAccessor accessor = (LivingEntityAccessor) player;
        if (accessor.vanita$noJumpDelay() > 2) accessor.vanita$setNoJumpDelay(2);
        if (usingBlocked() || pathing()) return;
        if (player.isFallFlying()) {
            player.xBob = 0;
            player.yBob = 0;
        }
        if (held.size() >= 40) flush();
        if (player.isInLiquid() || MC.level.getBlockState(player.blockPosition()).is(Blocks.COBWEB)) {
            flush();
            return;
        }
        if (compensate.get()) {
            if (--compensateTicks == 0) flush();
            return;
        }
        if (compensateTicks != 0) {
            compensateTicks = 0;
            flush();
        }
    }

    private void bounceTickPost(LocalPlayer player) {
        swapNow = swapping();
        if (player.isFallFlying() && groundTicks > 5) {
            player.stopFallFlying();
            return;
        }
        if (player.isInLiquid() || MC.level.getBlockState(player.blockPosition()).is(Blocks.COBWEB) || usingBlocked() || pathing() || !bounceWearing()) return;
        if (!reallyFlying(player) && groundTicks < 3 && !swapNow) {
            player.startFallFlying();
            sendStart(player);
        }
        if (infDurability.get() && !swapNow) {
            click(player, 6, 0, ContainerInput.PICKUP);
            click(player, 6, 0, ContainerInput.PICKUP);
            sendStart(player);
        }
        if (!player.horizontalCollision) {
            if (MoveUtil.moving(player)) {
                player.setSprinting(true);
                if (player.isFallFlying()) player.setShiftKeyDown(false);
            }
            if (player.onGround() && compensate.get()) compensateTicks = 3;
        }
        if (pitchLock.get() && !silent.get()) player.setXRot(bouncePitch.getFloat());
    }

    private void flush() {
        LocalPlayer player = MC.player;
        if (player == null || MC.getConnection() == null) {
            held.clear();
            return;
        }
        flushing = true;
        try {
            Packet<?> packet;
            while ((packet = held.poll()) != null) MC.getConnection().send(packet);
        } finally {
            flushing = false;
        }
    }

    // ---------------------------------------------------------------- helpers

    private static double[] horizontal(LocalPlayer player, MoveEvent event, double speed) {
        double[] motion = MoveUtil.moving(player) ? MoveUtil.strafe(player, speed) : new double[] {0, 0};
        event.setHorizontal(motion[0], motion[1]);
        return motion;
    }

    private static void setDeltaY(LocalPlayer player, double y) {
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x, y, motion.z);
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
