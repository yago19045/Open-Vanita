package vanita.client.impl.modules.categories.movement;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec2;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.mixin.LocalPlayerAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Sprints automatically. DirectionSpoof (Mio's) sprints in every direction: when you walk without W, the movement
 * packet looks the way you walk, so for the server (Grim simulates the move with the packet's yaw) you only ever sprint
 * forward. The camera is not turned. Any other module's aim outranks it, and MoveFix then stops the sprint when the
 * walk is not forward for that aim.
 */
@AutoService(Module.class)
public class Sprint extends Module {
    public final BooleanSetting antiSwim = bool("AntiSwim", "Prevents auto sprint from triggering swimming in water unless holding sprint key.", true);
    public final BooleanSetting directionSpoof = bool("DirectionSpoof", "Sprints in every direction: the server sees you look the way you walk, so the sprint is always forward for the anticheat", false);

    /** Under every other aim: the spoof only takes a packet nothing else wants. */
    private static final int PRIORITY = 1;

    /** This tick asked for the walking direction: the sprint may go on without W. */
    private boolean spoofing;

    public Sprint() {
        super("Sprint", "Automatically sprints", Category.MOVEMENT);
    }

    private static Sprint active() {
        Sprint module = Manager.MODULE.get(Sprint.class);
        return module != null && module.isEnabled() ? module : null;
    }

    private static boolean canSprint(LocalPlayer player) {
        if (player.isSpectator()) return false;
        if (player.isUsingItem()) return false;
        if (player.isShiftKeyDown()) return false;
        if (player.isCrouching()) return false;
        if (player.isPassenger()) return false;
        if (player.isFallFlying()) return false;
        if (player.isSleeping()) return false;
        if (player.getFoodData().getFoodLevel() <= 6 && !player.getAbilities().mayfly) return false;
        return !player.hasEffect(MobEffects.BLINDNESS);
    }

    @Override
    public void onTick() {
        if (MC.player == null || MC.level == null) return;
        if (!canSprint(MC.player)) return;
        boolean moving = MC.player.input.keyPresses.forward()
                || directionSpoof.get() && (MC.options.keyDown.isDown() || MC.options.keyLeft.isDown() || MC.options.keyRight.isDown());
        if (!moving) return;

        if (antiSwim.get() && (MC.player.isInWater() || MC.player.isSwimming() || MC.player.isUnderWater())) {
            if (!MC.options.keySprint.isDown()) {
                if (MC.player.isSwimming()) {
                    MC.player.setSprinting(false);
                }
                return;
            }
        }

        if (!MC.player.isSprinting()) {
            MC.player.setSprinting(true);
        }
    }

    /** LocalPlayer.aiStep HEAD: walking without W, the packet asks to look the way you walk. */
    @Override
    public void onUpdate(UpdateEvent event) {
        spoofing = false;
        LocalPlayer player = MC.player;
        if (player == null || !directionSpoof.get() || !canSprint(player)) return;
        if (player.getAbilities().flying || player.isInWater() || player.isSwimming() || player.isInLava()) return;
        float forward = (MC.options.keyUp.isDown() ? 1 : 0) - (MC.options.keyDown.isDown() ? 1 : 0);
        float left = (MC.options.keyLeft.isDown() ? 1 : 0) - (MC.options.keyRight.isDown() ? 1 : 0);
        // With W held the sprint is already forward; with nothing held there is no walk to face.
        if (forward > 0 || forward == 0 && left == 0) return;
        AimArbiter.request(this, PRIORITY, walkYaw(player.getYRot(), left, forward), player.getXRot());
        spoofing = true;
    }

    @Override
    public void onDisable() {
        spoofing = false;
    }

    /** The yaw you walk towards, for keys {@code left} (A minus D) and {@code forward} (W minus S). */
    public static float walkYaw(float yaw, float left, float forward) {
        return yaw - (float) Math.toDegrees(Math.atan2(left, forward));
    }

    /** MixinLocalPlayer: vanilla stops (or does not start) a sprint without W; the spoof keeps it going. */
    public static boolean sprintsWithoutForward() {
        Sprint module = active();
        return module != null && module.spoofing;
    }

    /** MixinLivingEntity, MoveFix: DirectionSpoof judges the sprint by where you walk, not by how the keys turned. */
    public static boolean judgesByWalk() {
        Sprint module = active();
        return module != null && module.directionSpoof.get();
    }

    /**
     * The walk is not forward for {@code aim} (more than the 45 degrees of W with A or D), so Grim would flag the
     * sprint. {@code moveYaw} is the yaw the move goes with.
     */
    public static boolean walkNotForward(LocalPlayer player, float moveYaw, float aim) {
        Vec2 move = player.input.getMoveVector();
        if (move.lengthSquared() == 0) return false;
        return Mth.degreesDifferenceAbs(walkYaw(moveYaw, move.x, move.y), aim) > 46.0f;
    }

    /**
     * MixinMultiPlayerGameMode, useItemOn: your own right click on a block goes with your real look, so the packet
     * that spoofed the walk is turned back first (Grim checks the placement against the last rotation sent).
     */
    public static void beforeUseOn(LocalPlayer player, BlockHitResult hit) {
        Sprint module = active();
        if (module == null || !module.directionSpoof.get() || hit != MC.hitResult) return;
        LocalPlayerAccessor accessor = (LocalPlayerAccessor) player;
        if (Mth.degreesDifferenceAbs(accessor.vanita$getYRotLast(), player.getYRot()) < 1.0f
                && Math.abs(accessor.vanita$getXRotLast() - player.getXRot()) < 1.0f) return;
        AimArbiter.sendNow(player.getYRot(), player.getXRot());
    }
}
