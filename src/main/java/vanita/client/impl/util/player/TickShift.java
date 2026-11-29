package vanita.client.impl.util.player;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import vanita.client.mixin.LivingEntityAccessor;
import vanita.client.mixin.SwingStateAccessor;

import java.util.HashMap;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Extra player ticks inside one game tick, as Mio's tick rate: Warp's dash and HoleSnap's Shift ask for a rate and the
 * player ticks (and sends its movement) that many times per game tick. The highest rate asked for wins. During an
 * extra tick the combat hooks of LocalPlayer.tick stay quiet. Client thread only.
 */
public final class TickShift {
    private static final Map<Object, Integer> RATES = new HashMap<>();
    private static boolean extra;

    private TickShift() {}

    public static void request(Object owner, int rate) {
        RATES.put(owner, rate);
    }

    public static void release(Object owner) {
        RATES.remove(owner);
    }

    /** An extra tick is running now. */
    public static boolean extra() {
        return extra;
    }

    /** MixinMinecraft, tick HEAD: the extra ticks for this game tick. */
    public static void run() {
        LocalPlayer player = MC.player;
        if (RATES.isEmpty() || player == null || MC.level == null || player.isPassenger() || !player.isAlive()) return;
        int rate = 1;
        for (int value : RATES.values()) rate = Math.max(rate, value);
        for (int i = 1; i < rate; i++) tickOnce(player);
    }

    /** One more LocalPlayer.tick; what only animates or counts down per real tick is put back. */
    private static void tickOnce(LocalPlayer player) {
        int useLeft = player.getUseItemRemainingTicks();
        float moveDist = player.moveDist;
        SwingStateAccessor swing = (SwingStateAccessor) ((LivingEntityAccessor) player).vanita$swingState();
        LivingEntity.SwingDescription currentSwing = swing.vanita$currentSwing();
        int swingTicks = swing.vanita$ticks();
        float swingAnim = swing.vanita$animation();
        float oSwingAnim = swing.vanita$oldAnimation();
        extra = true;
        try {
            player.tick();
            // 26.3: the movement packet goes in sendChanges, no longer inside LocalPlayer.tick.
            player.sendChanges();
        } finally {
            extra = false;
        }
        ((LivingEntityAccessor) player).vanita$setUseItemRemaining(useLeft);
        player.moveDist = moveDist;
        swing.vanita$setCurrentSwing(currentSwing);
        swing.vanita$setTicks(swingTicks);
        swing.vanita$setAnimation(swingAnim);
        swing.vanita$setOldAnimation(oSwingAnim);
    }
}
