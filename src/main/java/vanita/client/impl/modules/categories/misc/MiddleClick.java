package vanita.client.impl.modules.categories.misc;

import net.minecraft.ChatFormatting;
import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import vanita.client.impl.event.events.MouseInputEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.keyboard.KeyCodes;
import vanita.client.impl.util.player.HotbarSwap;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's MiddleClick: a middle click on a player adds or removes them as a friend, and while you fly with an elytra it
 * uses a firework rocket from your hands, hotbar or inventory instead.
 */
@AutoService(Module.class)
public class MiddleClick extends Module {
    public final BooleanSetting friends = bool("Friends", "Middle click a player to friend or unfriend them", true);
    public final BooleanSetting fireworks = bool("Fireworks", "Middle click while flying uses a rocket", true);
    public final BooleanSetting alternative = bool("Alternative", "Takes the rocket with an inventory swap, even from the hotbar", false).in(fireworks);

    public MiddleClick() {
        super("MiddleClick", "Middle click actions", Category.MISC);
        drawn.set(false);
        listen(MouseInputEvent.class, this::onMouse);
    }

    private void onMouse(MouseInputEvent event) {
        LocalPlayer player = MC.player;
        // MouseInputEvent carries GLFW buttons (see KeyCodes).
        if (event.button() != KeyCodes.mouseToGlfw(InputConstants.MOUSE_BUTTON_MIDDLE) || event.action() != InputConstants.PRESS) return;
        if (player == null || MC.level == null || MC.gameMode == null || MC.gui.screen() != null) return;
        if (fireworks.get() && player.isFallFlying()) {
            useRocket(player);
            return;
        }
        if (!friends.get() || !(MC.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof Player target)) return;
        String name = target.getGameProfile().name();
        if (Manager.FRIEND.contains(name)) {
            Manager.FRIEND.remove(name);
            ChatUtil.sendInfo(ChatFormatting.RED + "Removed friend " + ChatFormatting.WHITE + name);
        } else {
            Manager.FRIEND.add(name);
            ChatUtil.sendInfo(ChatFormatting.GREEN + "Added friend " + ChatFormatting.WHITE + name);
        }
    }

    /** Uses a rocket from the hands, else from the hotbar or inventory. ElytraFly GrimDurability uses it too. */
    public void useRocket(LocalPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (player.getItemInHand(hand).is(Items.FIREWORK_ROCKET)) {
                MC.gameMode.useItem(player, hand);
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
        if (any == -1) return;
        boolean alt = hotbar == -1 || alternative.get();
        HotbarSwap.run(alt ? HotbarSwap.SwapMode.Alt : HotbarSwap.SwapMode.Silent, alt ? any : hotbar,
                () -> MC.gameMode.useItem(player, InteractionHand.MAIN_HAND));
    }
}
