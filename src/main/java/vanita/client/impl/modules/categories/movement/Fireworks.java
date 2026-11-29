package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.MoveEvent;
import vanita.client.impl.event.events.TickPostEvent;
import vanita.client.impl.event.events.UseItemEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.combat.AutoMace;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.MoveUtil;
import vanita.client.mixin.FireworkRocketEntityAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Fireworks. AntiWaste: a rocket aimed at a block is used as a boost, not placed. Boost: rockets push you
 * BoostFactor harder (WithElytraFly adds it to ElytraFly's speed too). AutoLaunch: fires a rocket whenever the last one
 * burnt out and Delay passed (OnlyFirst: just the first; Await: you hang still waiting). FastLaunch: a rocket fired in
 * the air without an elytra on swaps one on for Ticks ticks so it carries you; Flight steers that launch.
 */
@AutoService(Module.class)
public class Fireworks extends Module {
    private static Fireworks instance;

    public final BooleanSetting antiWaste = bool("AntiWaste", "A rocket on a block boosts instead of being placed", true);
    public final BooleanSetting boost = bool("Boost", "Rockets push harder", false);
    public final BooleanSetting withElytraFly = bool("WithElytraFly", "Boost: adds to ElytraFly's speed too", boost::get, true);
    public final NumberSetting boostFactor = num("BoostFactor", "Boost: the extra push", boost::get, 0, 3, 0, 0.05, null, null);
    public final BooleanSetting autoLaunch = bool("AutoLaunch", "Fires rockets by itself while you glide", false);
    public final BooleanSetting onlyElytraFly = bool("OnlyElytraFly", "AutoLaunch: only with ElytraFly on", autoLaunch::get, true);
    public final BooleanSetting onlyFirst = bool("OnlyFirst", "AutoLaunch: only the first rocket of a flight", autoLaunch::get, false);
    public final BooleanSetting await = bool("Await", "AutoLaunch: you hang still until the next rocket", autoLaunch::get, false);
    public final NumberSetting delay = num("Delay", "AutoLaunch: time between rockets", autoLaunch::get, 0, 5, 0, 0.1, null, null).withSuffix("s");
    public final BooleanSetting fastLaunch = bool("FastLaunch", "A rocket without an elytra on swaps one on for the launch", false);
    public final NumberSetting ticks = num("Ticks", "FastLaunch: how long the elytra stays on", fastLaunch::get, 3, 40, 10, 1, null, null);
    public final BooleanSetting flight = bool("Flight", "FastLaunch: steer the launch with the keys", fastLaunch::get, false);
    public final NumberSetting horizontal = num("Horizontal", "Flight: horizontal speed", () -> fastLaunch.get() && flight.get(), 0, 3, 1, 0.05, null, null);
    public final NumberSetting vertical = num("Vertical", "Flight: jump and sneak speed", () -> fastLaunch.get() && flight.get(), 0, 1, 0.2, 0.05, null, null);

    private long lastLaunch;
    private boolean launched;
    /** FastLaunch: ticks the elytra still goes on. */
    private int remaining;
    private int ramp;
    private boolean finish;
    /** FastLaunch: the next rocket tick counts from 1, so Boost ramps from the start. */
    private boolean freshRocket;

    public Fireworks() {
        super("Fireworks", "Enhances the usage of firework rockets", Category.MOVEMENT);
        instance = this;
        listen(UseItemEvent.class, this::onUseItem);
        listen(TickPostEvent.class, e -> onTickPost());
        listen(MoveEvent.class, this::onMove);
    }

    @Override
    public void onDisable() {
        remaining = 0;
        finish = false;
    }

    private static Fireworks active() {
        Fireworks module = instance;
        return module != null && module.isEnabled() && MC.player != null ? module : null;
    }

    /** MixinMultiPlayerGameMode, useItemOn HEAD: AntiWaste turns the block click into a plain use. */
    public static boolean antiWaste(InteractionHand hand) {
        Fireworks module = active();
        return module != null && module.antiWaste.get() && MC.player.getItemInHand(hand).is(Items.FIREWORK_ROCKET);
    }

    /** MixinLivingEntity, isFallFlying HEAD: FastLaunch glides while the elytra is swapped on and off. */
    public static boolean forcesFlying() {
        Fireworks module = active();
        return module != null && module.fastLaunch.get() && module.remaining > 0;
    }

    /** MixinSoundManager: FastLaunch's armor sounds. */
    public static boolean mutesEquip() {
        Fireworks module = active();
        return module != null && module.remaining > 0;
    }

    /** The extra push a rocket gives; ElytraFly asks with {@code fromFirework} false. */
    public static float boostFactor(boolean fromFirework) {
        Fireworks module = active();
        if (module == null || !module.boost.get()) return 0;
        if ((fromFirework || module.withElytraFly.get()) && module.rocketActive()) return module.boostFactor.getFloat();
        return 0;
    }

    /** MixinFireworkRocketEntity, right after a rocket pushed the entity it carries. */
    public static void afterBoost(FireworkRocketEntity rocket, LivingEntity carried) {
        Fireworks module = active();
        if (module == null || carried != MC.player) return;
        if (module.freshRocket) {
            rocket.tickCount = 1;
            module.freshRocket = false;
        }
        float factor = boostFactor(true);
        if (factor == 0) return;
        if (factor > 0.5) factor = Mth.clamp(0.2f + 0.3f * rocket.tickCount, 0, factor);
        if (module.remaining > 0) {
            Vec3 look = carried.getLookAngle().scale(factor);
            carried.push(look.x, look.y, look.z);
        } else {
            float yaw = (float) Math.toRadians(carried.getYRot());
            carried.push(Mth.sin(yaw) * -factor, 0, Mth.cos(yaw) * factor);
        }
    }

    public long lastLaunch() {
        return lastLaunch;
    }

    /** A rocket fired within half a second, or one still carrying you. */
    public boolean rocketActive() {
        if (System.currentTimeMillis() - lastLaunch < 500) return true;
        if (MC.level == null) return false;
        for (Entity entity : MC.level.entitiesForRendering()) {
            if (entity instanceof FireworkRocketEntity && ((FireworkRocketEntityAccessor) entity).vanita$attached() == MC.player) return true;
        }
        return false;
    }

    private void onUseItem(UseItemEvent event) {
        LocalPlayer player = MC.player;
        if (event.isCancelled() || !canFastLaunch(player) || !player.getItemInHand(event.hand()).is(Items.FIREWORK_ROCKET)) return;
        ramp = 0;
        swapAndFly(player);
        remaining = ticks.getInt();
        freshRocket = true;
    }

    private boolean canFastLaunch(LocalPlayer player) {
        return fastLaunch.get() && !player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) && !player.onGround() && findElytra(player) != -1;
    }

    private void onTickPost() {
        LocalPlayer player = MC.player;
        if (player == null || MC.gameMode == null) return;
        if (finish) {
            player.setShiftKeyDown(false);
            Input keys = player.input.keyPresses;
            player.connection.send(new ServerboundPlayerInputPacket(new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), false, keys.sprint())));
            finish = false;
            if (!player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) player.stopFallFlying();
        }
        if (remaining > 0) {
            swapAndFly(player);
            remaining--;
            finish = remaining == 0;
        }
        if (!autoLaunch.get() || AutoMace.engaged()) return;
        ElytraFly elytraFly = Manager.MODULE.get(ElytraFly.class);
        if (onlyElytraFly.get() && (elytraFly == null || !elytraFly.isEnabled())) return;
        if (!player.isFallFlying()) lastLaunch = 0;
        if (System.currentTimeMillis() - lastLaunch < delay.getDouble() * 1000 || rocketActive()) return;
        if (!player.isFallFlying()) launched = false;
        if (launched && onlyFirst.get()) return;
        launch(player);
    }

    private void launch(LocalPlayer player) {
        if (!player.isFallFlying()) return;
        for (InteractionHand hand : InteractionHand.values()) {
            if (player.getItemInHand(hand).is(Items.FIREWORK_ROCKET)) {
                MC.gameMode.useItem(player, hand);
                lastLaunch = System.currentTimeMillis();
                launched = true;
                return;
            }
        }
        int hotbar = -1;
        int any = -1;
        for (int slot = 0; slot < 36; slot++) {
            if (!player.getInventory().getItem(slot).is(Items.FIREWORK_ROCKET)) continue;
            if (slot < 9 && hotbar == -1) hotbar = slot;
            if (any == -1) any = slot;
        }
        if (any != -1) {
            boolean alt = hotbar == -1;
            HotbarSwap.run(alt ? HotbarSwap.SwapMode.Alt : HotbarSwap.SwapMode.Silent, alt ? any : hotbar,
                    () -> MC.gameMode.useItem(player, InteractionHand.MAIN_HAND));
            lastLaunch = System.currentTimeMillis();
        }
        launched = true;
    }

    private void onMove(MoveEvent event) {
        LocalPlayer player = MC.player;
        if (player == null) return;
        if (fastLaunch.get() && flight.get() && remaining > 1 && rocketActive()) steer(player, event);
        if (player.isFallFlying() && autoLaunch.get() && await.get() && !rocketActive()) event.setMovement(Vec3.ZERO);
    }

    private void steer(LocalPlayer player, MoveEvent event) {
        double y = -0.001;
        if (player.input.keyPresses.jump()) y = vertical.getDouble();
        else if (player.input.keyPresses.shift()) y = -vertical.getDouble();
        double speed = horizontal.getDouble();
        if (speed > 1.6) {
            speed = Mth.clamp(1.6 + ramp * 0.1, 1.6, speed);
            ramp++;
        }
        double[] motion = MoveUtil.moving(player) ? MoveUtil.strafe(player, speed) : new double[] {0, 0};
        Vec3 movement = new Vec3(motion[0], y, motion[1]);
        player.setDeltaMovement(movement);
        event.setMovement(movement);
    }

    /** The elytra goes on for one START_FALL_FLYING and back where it was. */
    private void swapAndFly(LocalPlayer player) {
        int slot = findElytra(player);
        if (slot == -1) return;
        boolean inventory = slot >= 9;
        int hotbar = inventory ? 0 : slot;
        int container = player.inventoryMenu.containerId;
        if (inventory) MC.gameMode.handleContainerInput(container, slot, 0, ContainerInput.SWAP, player);
        MC.gameMode.handleContainerInput(container, 6, hotbar, ContainerInput.SWAP, player);
        player.connection.send(new ServerboundPlayerCommandPacket(player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
        player.startFallFlying();
        MC.gameMode.handleContainerInput(container, 6, hotbar, ContainerInput.SWAP, player);
        if (inventory) MC.gameMode.handleContainerInput(container, slot, 0, ContainerInput.SWAP, player);
    }

    private static int findElytra(LocalPlayer player) {
        for (int i = 0; i < 9; i++) if (player.getInventory().getItem(i).is(Items.ELYTRA)) return i;
        for (int i = 9; i < 36; i++) if (player.getInventory().getItem(i).is(Items.ELYTRA)) return i;
        return -1;
    }
}
