package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.MoveUtil;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's EntityControl. EntitySpeed: what you ride moves at Speed blocks per tick where you look (MixinEntity);
 * Flight flies it (jump up, sprint or Glide down, a tiny hover otherwise). CopyYaw turns it with you; HorseJump makes
 * every horse jump a full one (MixinLocalPlayer).
 */
@AutoService(Module.class)
public class EntityControl extends Module {
    private static final double HOVER = 0.04125000163912773;

    public final BooleanSetting entitySpeed = bool("EntitySpeed", "Moves what you ride faster", true);
    public final NumberSetting speed = num("Speed", "Blocks per tick", 0.1, 20, 1, 0.1, null, null).in(entitySpeed);
    public final BooleanSetting noCollision = bool("NoCollision", "Stops pushing while it runs into a wall", true).in(entitySpeed);
    public final BooleanSetting flight = bool("Flight", "Flies what you ride", false).in(entitySpeed);
    public final NumberSetting vertical = num("Vertical", "Flight: vertical speed, tenths of a block per tick", () -> flight.get(), 0, 20, 10, 0.5, null, null).in(entitySpeed);
    public final BooleanSetting glide = bool("Glide", "Flight: sinks unless you jump", false).in(entitySpeed);
    public final BooleanSetting accelerate = bool("Accelerate", "Speeds up over time", false).in(entitySpeed);
    public final BooleanSetting copyYaw = bool("CopyYaw", "Turns what you ride where you look", false);
    public final BooleanSetting horseJump = bool("HorseJump", "Horse jumps are always full", true);

    private long start;
    private boolean hoverUp;
    private AbstractBoat noGravity;

    public EntityControl() {
        super("EntityControl", "Helps with riding entities", Category.MOVEMENT);
        listen(PacketEvent.Receive.class, e -> {
            if (e.packet() instanceof ClientboundTeleportEntityPacket) start = System.currentTimeMillis();
        });
    }

    @Override
    public void onEnable() {
        start = System.currentTimeMillis();
    }

    @Override
    public void onDisable() {
        restoreGravity();
    }

    private static EntityControl active() {
        EntityControl module = Manager.MODULE.get(EntityControl.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** MixinLocalPlayer: the riding jump's charge. */
    public static float jumpScale(float scale) {
        EntityControl module = active();
        return module != null && module.horseJump.get() ? 1f : scale;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null) return;
        if (!MoveUtil.moving(player)) start = System.currentTimeMillis();
        Entity vehicle = player.getVehicle();
        if (vehicle != noGravity || !flight.get() || !entitySpeed.get()) restoreGravity();
        if (vehicle != null && copyYaw.get()) vehicle.setYRot(player.getYRot());
    }

    /** MixinEntity: the move of the vehicle the local player controls; {@code movement} unchanged when not ours. */
    public static Vec3 vehicleMove(Entity vehicle, Vec3 movement) {
        EntityControl module = active();
        LocalPlayer player = MC.player;
        if (module == null || player == null || player.getVehicle() != vehicle || !module.entitySpeed.get()) return movement;
        return module.move(player, vehicle, movement);
    }

    private Vec3 move(LocalPlayer player, Entity vehicle, Vec3 movement) {
        if (vehicle instanceof LivingEntity living && living.getItemBySlot(EquipmentSlot.SADDLE).isEmpty() && !(vehicle instanceof AbstractHorse)) {
            return movement;
        }
        if (noCollision.get() && vehicle.horizontalCollision) return movement;
        double value = Math.min(speed.getDouble(), 19.99);
        if (accelerate.get()) value = MoveUtil.accelerated(speed.getDouble(), 0.1, speed.getDouble(), start);
        double[] v = MoveUtil.strafe(player, value);
        double y = movement.y;
        if (flight.get()) {
            if (vehicle instanceof AbstractBoat boat && !boat.isNoGravity()) {
                restoreGravity();
                boat.setNoGravity(true);
                noGravity = boat;
            }
            double up = vertical.getDouble() / 10.0;
            if (MC.options.keyJump.isDown()) y = up;
            else if (glide.get() || MC.options.keySprint.isDown()) y = -up;
            else y = hoverUp ? HOVER : -HOVER;
        }
        hoverUp = !hoverUp;
        return new Vec3(v[0], y, v[1]);
    }

    private void restoreGravity() {
        if (noGravity != null) noGravity.setNoGravity(false);
        noGravity = null;
    }
}
