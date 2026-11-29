package vanita.client.mixin;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.InputEvent;
import vanita.client.impl.grim.GrimFakeTick;
import vanita.client.impl.grim.GrimMoveSync;
import vanita.client.impl.modules.categories.movement.NoSlow;
import vanita.client.impl.modules.categories.render.Freecam;

/**
 * Freecam: the movement keys fly the camera, so the player gets none of them. InputEvent: modules press keys.
 * GrimMoveSync: in GrimV3 the keys turn with the locked rotation.
 */
@Mixin(KeyboardInput.class)
public abstract class MixinKeyboardInput extends ClientInput {

    @Inject(method = "tick", at = @At("TAIL"))
    private void vanita$freecamFreezesPlayer(CallbackInfo ci) {
        // GrimFakeTick: no keys in the held tick, so the player stays where the server has it.
        if (Freecam.active() || GrimFakeTick.withholds()) {
            this.keyPresses = Input.EMPTY;
            this.moveVector = Vec2.ZERO;
            return;
        }
        Input changed = Events.post(new InputEvent(this.keyPresses)).input();
        // GrimV3 MovementSync: last, after every module pressed its keys, they turn with the locked rotation.
        changed = GrimMoveSync.input(Minecraft.getInstance().player, changed);
        if (changed.equals(this.keyPresses)) return;
        this.keyPresses = changed;
        // As KeyboardInput.tick does from the keys.
        this.moveVector = new Vec2(vanita$impulse(changed.left(), changed.right()), vanita$impulse(changed.forward(), changed.backward())).normalized();
    }

    /** NoSlow GuiMove: with a screen open the movement keys are read from the keyboard itself. */
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z"))
    private boolean vanita$guiMove(KeyMapping key) {
        return NoSlow.keyDown(key);
    }

    private static float vanita$impulse(boolean positive, boolean negative) {
        return positive == negative ? 0f : positive ? 1f : -1f;
    }
}
