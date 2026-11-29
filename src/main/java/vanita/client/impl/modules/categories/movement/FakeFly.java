package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Items;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.combat.AutoMace;
import vanita.client.impl.modules.categories.render.Freecam;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.mixin.FireworkRocketEntityAccessor;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Elytra flight with a chestplate on. While the client is not gliding (and, with AutoBoost, every quarter second a
 * rocket is due), one pulse puts the elytra on, sends START_FALL_FLYING, fires a rocket and takes the elytra off
 * again; the client keeps gliding until the server says otherwise. The glide flies level at Pitch towards the keys you
 * hold, up at 45 degrees with jump and down with sneak, and you stay standing. With no keys held the move freezes
 * (Tickable lets one tick through every Time). AutoMace steers it when it follows someone.
 */
@AutoService(Module.class)
public class FakeFly extends Module {
    private static FakeFly INSTANCE;

    public enum Freeze { Tickable, Force, None }

    private static final int CHEST_MENU_SLOT = InventoryMenu.ARMOR_SLOT_START + 1;
    /** The hotbar slot an inventory elytra passes through on its way to the chest. */
    private static final int BRIDGE_HOTBAR = 8;
    private static final long BOOST_PULSE_MS = 250L;
    /** Over every module's aim, so the packet carries the rotation the glide flies with. */
    private static final int HIGH_PRIORITY = 60;

    public final BooleanSetting autoBoost = bool("AutoBoost", "Fires a rocket when none of yours is burning", true);
    public final BooleanSetting autoJump = bool("AutoJump", "Jumps off the ground to take off", true);
    public final EnumSetting<Freeze> freeze = enm("Freeze", "Holds you still with no keys held. Tickable lets one tick through every Time", Freeze.Tickable);
    public final BooleanSetting grimFix = bool("GrimFix", "Taps sneak after the glide starts", false);
    public final BooleanSetting highPriority = bool("HighPriority", "Its rotation goes over every module's", () -> this.rotate.get(), true);
    public final BooleanSetting muteSwap = bool("MuteSwap", "Silences the armor sound of swapping the elytra and chestplate", true);
    public final NumberSetting pitch = num("Pitch", "The pitch the glide flies at", () -> this.rotate.get(), -90, 90, 0, 1, null, null);
    public final NumberSetting rocketDelay = num("RocketDelay", "Seconds between rockets", autoBoost::get, 0, 5, 0.5, 0.1, null, null).withSuffix("s");
    public final BooleanSetting rotate = bool("Rotate", "Turns towards the keys you hold", true);
    public final NumberSetting time = num("Time", "Tickable: how long it holds still between ticks", () -> freeze.get() == Freeze.Tickable, 0, 5000, 1000, 50, null, null).withSuffix("ms");

    private float yaw;
    private float pitchAim;
    private boolean idle;
    private boolean steering;
    private boolean cancelTravel;
    private long lastPulse;
    private long lastRocket;
    private long lastTick;

    public FakeFly() {
        super("FakeFly", "Elytra flight with a chestplate on; AutoMace flies with it", Category.MOVEMENT);
        INSTANCE = this;
    }

    public static FakeFly get() {
        return INSTANCE;
    }

    @Override
    public void onEnable() {
        idle = false;
        steering = false;
        cancelTravel = false;
        lastPulse = 0L;
        lastRocket = 0L;
        lastTick = System.currentTimeMillis();
        if (MC.player != null) {
            yaw = MC.player.getYRot();
            pitchAim = MC.player.getXRot();
        }
    }

    @Override
    public void onDisable() {
        steering = false;
        cancelTravel = false;
    }

    /** MixinLivingEntity, travel HEAD: no keys held, no move. */
    /** MixinSoundManager: the elytra goes on and off the chest every pulse, its armor sound stays quiet. */
    public static boolean mutesEquip() {
        FakeFly module = INSTANCE;
        return module != null && module.isEnabled() && module.muteSwap.get();
    }

    public static boolean cancelsTravel() {
        FakeFly module = INSTANCE;
        return module != null && module.isEnabled() && module.cancelTravel;
    }

    /** MixinLivingEntity, travel HEAD: the glide flies with the rotation the packet carries. */
    public static boolean steering() {
        FakeFly module = INSTANCE;
        return module != null && module.isEnabled() && module.steering;
    }

    /** MixinEntity, getPose: you stand while the client glides, as the server sees you. */
    public static boolean standing() {
        FakeFly module = INSTANCE;
        return module != null && module.isEnabled();
    }

    /** MixinLocalPlayer, LocalPlayer.tick HEAD, after AutoMace. */
    public static void preTick() {
        FakeFly module = INSTANCE;
        if (module != null && module.isEnabled()) module.tick();
    }

    private void tick() {
        LocalPlayer player = MC.player;
        steering = false;
        cancelTravel = false;
        if (player == null || MC.level == null || MC.gameMode == null || MC.getConnection() == null) return;
        boolean following = AutoMace.engaged();
        aim(player, following);
        if (rotate.get() && !following) {
            AimArbiter.request(this, idle ? AimArbiter.MOVEMENT : highPriority.get() ? HIGH_PRIORITY : AimArbiter.MOVEMENT, yaw, pitchAim);
            steering = !idle;
        }
        freezeTravel(following);
        if (autoJump.get() && player.onGround() && !cancelTravel) jump(player);
        if (player.containerMenu == player.inventoryMenu) glide(player);
    }

    /**
     * The sprint jump pushes along the yaw: jump with the one the movement packet carries, as the travel does, or
     * the anticheat sees a push the packet's yaw can't make and sets you back to the ground.
     */
    private void jump(LocalPlayer player) {
        float camera = player.getYRot();
        float[] mace = AutoMace.steer();
        player.setYRot(mace != null ? mace[0] : steering ? yaw : camera);
        try {
            player.jumpFromGround();
        } finally {
            player.setYRot(camera);
        }
    }

    /** The rotation from the keys: towards them at Pitch, 45 up or down with jump or sneak, straight up or down with only those. */
    private void aim(LocalPlayer player, boolean following) {
        boolean forward = MC.options.keyUp.isDown();
        boolean back = MC.options.keyDown.isDown();
        boolean left = MC.options.keyLeft.isDown();
        boolean right = MC.options.keyRight.isDown();
        boolean jump = MC.options.keyJump.isDown();
        boolean sneak = MC.options.keyShift.isDown();
        boolean moving = forward != back || left != right;
        if (!moving) {
            if ((jump || sneak || following) && !Freecam.active()) {
                idle = false;
                pitchAim = jump ? -89f : sneak ? 89f : pitch.getFloat();
            } else {
                idle = true;
            }
            return;
        }
        if (Freecam.active()) {
            idle = true;
        } else {
            idle = false;
            pitchAim = jump ? -45f : sneak ? 45f : pitch.getFloat();
        }
        yaw = keyYaw(player.getYRot(), forward, back, left, right);
    }

    /** The yaw the held keys point to, kept within half a turn of {@code base}. */
    static float keyYaw(float base, boolean forward, boolean back, boolean left, boolean right) {
        float yaw = base;
        if (forward && !back) {
            if (left && !right) yaw -= 45f;
            else if (right && !left) yaw += 45f;
        } else if (back && !forward) {
            yaw += 180f;
            if (left && !right) yaw += 45f;
            else if (right && !left) yaw -= 45f;
        } else if (left && !right) {
            yaw -= 90f;
        } else if (right && !left) {
            yaw += 90f;
        }
        return Mth.wrapDegrees(yaw - base) + base;
    }

    private void freezeTravel(boolean following) {
        long now = System.currentTimeMillis();
        boolean hold = idle && !following && (freeze.get() == Freeze.Force || freeze.get() == Freeze.Tickable && now - lastTick < time.getDouble());
        if (hold) cancelTravel = true;
        else lastTick = now;
    }

    // ---- The glide ----

    private void glide(LocalPlayer player) {
        boolean airborne = !player.onGround() && !player.isInWater();
        if (player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
            if (!player.isFallFlying() && airborne) {
                startGlide(player);
                boost(player);
            } else if (player.isFallFlying()) {
                boost(player);
            }
            return;
        }
        int elytra = elytraSlot(player);
        if (elytra == -1 || !airborne || idle || AutoMace.closing()) return;
        long now = System.currentTimeMillis();
        boolean due = !player.isFallFlying() || now - lastPulse >= BOOST_PULSE_MS && rocketDue(player, now);
        if (!due) return;
        lastPulse = now;
        swapIn(player, elytra);
        startGlide(player);
        boost(player);
        swapOut(player, elytra);
    }

    private void startGlide(LocalPlayer player) {
        player.connection.send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
        if (grimFix.get() && !player.isShiftKeyDown()) {
            Input keys = player.input.keyPresses;
            player.connection.send(new ServerboundPlayerInputPacket(new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), true, keys.sprint())));
            player.connection.send(new ServerboundPlayerInputPacket(new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), false, keys.sprint())));
        }
        player.startFallFlying();
    }

    private boolean rocketDue(LocalPlayer player, long now) {
        return autoBoost.get() && !idle && !AutoMace.eatHold() && !rocketBurning(player) && now - lastRocket >= rocketDelay.getDouble() * 1000.0;
    }

    /** A rocket goes off from the hand, the hotbar or the inventory when one is due. */
    private void boost(LocalPlayer player) {
        long now = System.currentTimeMillis();
        if (!rocketDue(player, now)) return;
        int slot = rocketSlot(player);
        if (slot == -1) return;
        // The server turns you to the rotation the packet carries, and the rocket pushes along it: send the aim.
        float yRot = AimArbiter.yaw(player.getYRot());
        float xRot = AimArbiter.pitch(player.getXRot());
        Runnable use = () -> ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$startPrediction(MC.level,
                sequence -> new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, sequence, yRot, xRot));
        HotbarSwap.SwapMode mode = slot < Inventory.getSelectionSize() ? HotbarSwap.SwapMode.Silent : HotbarSwap.SwapMode.Alt;
        if (HotbarSwap.run(mode, slot, use)) lastRocket = now;
    }

    private int rocketSlot(LocalPlayer player) {
        if (player.getMainHandItem().is(Items.FIREWORK_ROCKET)) return player.getInventory().getSelectedSlot();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (player.getInventory().getItem(slot).is(Items.FIREWORK_ROCKET)) return slot;
        }
        return -1;
    }

    private static boolean rocketBurning(LocalPlayer player) {
        for (Entity entity : MC.level.entitiesForRendering()) {
            if (entity instanceof FireworkRocketEntity rocket && ((FireworkRocketEntityAccessor) rocket).vanita$attached() == player) return true;
        }
        return false;
    }

    private static int elytraSlot(LocalPlayer player) {
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (player.getInventory().getItem(slot).is(Items.ELYTRA)) return slot;
        }
        return -1;
    }

    /** The elytra onto the chest: a hotbar one in one swap, an inventory one through the last hotbar slot. */
    private static void swapIn(LocalPlayer player, int slot) {
        if (slot < Inventory.getSelectionSize()) {
            click(player, CHEST_MENU_SLOT, slot);
        } else {
            click(player, slot, BRIDGE_HOTBAR);
            click(player, CHEST_MENU_SLOT, BRIDGE_HOTBAR);
        }
    }

    /** {@link #swapIn} undone: the chestplate back on, the elytra back where it was. */
    private static void swapOut(LocalPlayer player, int slot) {
        if (slot < Inventory.getSelectionSize()) {
            click(player, CHEST_MENU_SLOT, slot);
        } else {
            click(player, CHEST_MENU_SLOT, BRIDGE_HOTBAR);
            click(player, slot, BRIDGE_HOTBAR);
        }
    }

    private static void click(LocalPlayer player, int menuSlot, int hotbar) {
        MC.gameMode.handleContainerInput(player.containerMenu.containerId, menuSlot, hotbar, ContainerInput.SWAP, player);
    }

    @Override
    public String getInfo() {
        return MC.player != null && MC.player.isFallFlying() ? "flying" : "arming";
    }
}
