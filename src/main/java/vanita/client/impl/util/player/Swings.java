package vanita.client.impl.util.player;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * Arm swings the way vanilla 26.3 does them. An attack or mining swing is a local swing of the main hand with the held
 * stack's attack animation followed by {@link ServerboundPunchPacket} (Minecraft.startAttack / continueAttack); the
 * packet has no hand, so it is always the main hand. A use or place swing is local only, with the stack's interact
 * animation (Minecraft.startUseItem): 26.3 sends no packet for it.
 */
public final class Swings {

    private Swings() {}

    /** An attack or mining swing with the main hand's attack animation: local swing, then the punch packet. */
    public static void attack(LocalPlayer player) {
        attack(player, player.getItemInHand(InteractionHand.MAIN_HAND).getAttackAnimation());
    }

    /**
     * An attack or mining swing with {@code animation}, for a caller that read it before the attack changed the held
     * stack (as startAttack does): local swing, then the punch packet.
     */
    public static void attack(LocalPlayer player, SwingAnimation animation) {
        player.swing(InteractionHand.MAIN_HAND, animation, false);
        player.connection.send(ServerboundPunchPacket.INSTANCE);
    }

    /** A use or place swing of {@code hand} with that hand's interact animation; local only. */
    public static void use(LocalPlayer player, InteractionHand hand) {
        use(player, hand, player.getItemInHand(hand).getInteractAnimation());
    }

    /**
     * A use or place swing of {@code hand} with {@code animation}, for a caller that read it before the use changed the
     * held stack (as startUseItem does); local only.
     */
    public static void use(LocalPlayer player, InteractionHand hand, SwingAnimation animation) {
        player.swing(hand, animation, false);
    }
}
