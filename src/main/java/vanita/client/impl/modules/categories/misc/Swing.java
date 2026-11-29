package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import vanita.client.impl.management.Manager;

import static vanita.client.impl.util.wrapper.Wrapper.MC;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's Swing: which hand you are seen swinging (Packet: only the server sees a swing, you do not), and how long a
 * swing takes, as in 1.8, 1.12 or the item's own, scaled by Speed.
 *
 * <p>Stuck freezes the attack animation at its lowest pose, as the stuck hand of 1.12: the swing plays down to that
 * pose and stays there while you keep attacking, until the held item swaps, which resets it.</p>
 */
@AutoService(Module.class)
public class Swing extends Module {
    public enum Hand {
        Mainhand(InteractionHand.MAIN_HAND), Offhand(InteractionHand.OFF_HAND), Packet(null), Vanilla(null);

        private final InteractionHand hand;

        Hand(InteractionHand hand) {
            this.hand = hand;
        }
    }

    public enum Type { Vanilla, OneEight, OneTwelve, Static, Stuck }

    public final EnumSetting<Hand> hand = enm("Hand", "The hand that swings", Hand.Mainhand);
    public final EnumSetting<Type> type = enm("Type", "How long a swing takes: the item's, 1.8, 1.12, Static, or Stuck (the swing freezes at its lowest pose until you swap)", Type.Vanilla);
    public final BooleanSetting staticSwing = bool("Static", "Keeps the swinging arm completely static on screen", false);
    public final NumberSetting speed = num("Speed", "Swing speed", 0.1, 3.0, 1.0, 0.1, null, null).withSuffix("x");

    /** The attack value Stuck freezes at: the arm dips below rest from f = 0.25 (sin(2 * sqrt(f) * pi) of submitArmWithItem) and bottoms out at 9/16, which hides the item; 0.3 keeps it low but in view. */
    private static final float STUCK_POINT = 0.3f;

    /** How long the frozen swing takes to finish once released: the rest of a 6 tick swing, from 0.3 to 1. */
    private static final long RELEASE_MS = 210;

    private boolean stuck;
    private long releaseStart;
    /** After a release, a swing already past the freeze point is skipped so it cannot snap the arm back to it. */
    private boolean waitLow;
    private int stuckSlot = -1;
    private Item stuckItem;

    public Swing() {
        super("Swing", "Changes your swinging hand", Category.MISC);
    }

    private static Swing active() {
        Swing module = Manager.MODULE.get(Swing.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /**
     * MixinLivingEntity.swing: the hand to show swinging, or null for no swing on your screen. {@code hand} is returned
     * unchanged when the module is off or set to Vanilla.
     */
    public static InteractionHand shownHand(InteractionHand hand) {
        Swing module = active();
        if (module == null || module.hand.get() == Hand.Vanilla) return hand;
        return module.hand.get().hand;
    }

    /**
     * MixinItemInHandRenderer: the attack value to draw for {@code hand}, given vanilla's {@code raw}. Stuck plays the
     * swing down to its frozen pose and holds it there; swapping the held item lets go of it, and the swing then plays
     * out to rest instead of snapping back.
     */
    public static float stuckValue(InteractionHand hand, float raw) {
        Swing module = active();
        LocalPlayer player = MC.player;
        if (module == null || player == null || module.type.get() != Type.Stuck || hand != InteractionHand.MAIN_HAND) return raw;
        int slot = player.getInventory().getSelectedSlot();
        Item item = player.getMainHandItem().getItem();
        long now = System.currentTimeMillis();
        if (slot != module.stuckSlot || item != module.stuckItem) {
            if (module.stuck) module.releaseStart = now;
            module.stuck = false;
            module.stuckSlot = slot;
            module.stuckItem = item;
        }
        if (module.stuck) return STUCK_POINT;
        if (module.releaseStart != 0) {
            // Released: the swing carries on from the frozen pose to its end (1 is the rest pose), like vanilla's would.
            float t = (now - module.releaseStart) / (float) RELEASE_MS;
            if (t < 1.0f) return STUCK_POINT + (1.0f - STUCK_POINT) * t;
            module.releaseStart = 0;
            module.waitLow = true;
        }
        if (module.waitLow) {
            if (raw >= STUCK_POINT) return 0.0f;
            module.waitLow = false;
        }
        if (raw < STUCK_POINT) return raw;
        module.stuck = true;
        return STUCK_POINT;
    }

    /** MixinFirstPersonHandsAndItems: Stuck keeps the main hand at full height through attacks and uses. */
    public static boolean keepsHandUp() {
        Swing module = active();
        return module != null && module.type.get() == Type.Stuck;
    }

    public static boolean changesHand() {
        Swing module = active();
        return module != null && module.hand.get() != Hand.Vanilla;
    }

    public static boolean isStatic() {
        Swing module = active();
        return module != null && (module.staticSwing.get() || module.type.get() == Type.Static);
    }

    /** MixinLivingEntity.getModifiedSwingDuration: the swing length in ticks, or -1 to keep vanilla's. */
    public static int duration(LivingEntity entity, int vanilla) {
        Swing module = active();
        if (module == null) return -1;
        int base = switch (module.type.get()) {
            case Vanilla, Static, Stuck -> vanilla;
            case OneEight -> 7;
            case OneTwelve -> 6;
        };
        int ticks = (int) (base / module.speed.getDouble());
        if (MobEffectUtil.hasDigSpeed(entity)) ticks -= 1 + MobEffectUtil.getDigSpeedAmplification(entity);
        else if (entity.hasEffect(MobEffects.MINING_FATIGUE)) ticks += (1 + entity.getEffect(MobEffects.MINING_FATIGUE).getAmplifier()) * 2;
        return Math.max(1, ticks);
    }
}
