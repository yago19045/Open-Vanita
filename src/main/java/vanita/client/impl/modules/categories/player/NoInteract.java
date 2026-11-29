package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Mio's NoInteract: right clicking a chest, furnace, anvil or other block with a block entity uses your item instead
 * of opening it. Cancel drops the click on the block; Shift sends it sneaking, so a block in hand is placed against it.
 */
@AutoService(Module.class)
public class NoInteract extends Module {
    public enum Mode { Cancel, Shift }

    public final EnumSetting<Mode> mode = enm("Mode", "Drop the click on the block, or send it sneaking", Mode.Cancel);
    public final BooleanSetting onlyFood = bool("OnlyFood", "Only while holding food", false);

    private boolean sneaking;
    /** Inside Minecraft.startUseItem: the click is yours, not a module placing against the block. */
    private static boolean userClick;

    public NoInteract() {
        super("NoInteract", "Stops you from opening containers by accident", Category.PLAYER);
    }

    /** MixinMinecraft, around startUseItem. */
    public static void userClick(boolean inside) {
        userClick = inside;
    }

    /** MixinMultiPlayerGameMode, useItemOn HEAD: the result to return instead, or null to go on. */
    public static InteractionResult beforeUseOn(LocalPlayer player, BlockHitResult hit) {
        NoInteract module = Manager.MODULE.get(NoInteract.class);
        if (!userClick || module == null || !module.isEnabled() || MC.gameMode == null) return null;
        InteractionHand hand = usableHand(player);
        if (!module.blocks(player.getItemInHand(hand), hit)) return null;
        if (module.mode.get() == Mode.Shift) {
            Input sent = player.getLastSentInput();
            if (!sent.shift()) {
                player.connection.send(new ServerboundPlayerInputPacket(withShift(sent, true)));
                module.sneaking = true;
            }
            MC.gameMode.useItem(player, hand);
            return null;
        }
        MC.gameMode.useItem(player, hand);
        return InteractionResult.FAIL;
    }

    /** MixinMultiPlayerGameMode, useItemOn RETURN: lets go of Shift's sneak. */
    public static void afterUseOn(LocalPlayer player) {
        NoInteract module = Manager.MODULE.get(NoInteract.class);
        if (module == null || !module.sneaking) return;
        module.sneaking = false;
        player.connection.send(new ServerboundPlayerInputPacket(withShift(player.getLastSentInput(), false)));
    }

    private boolean blocks(ItemStack stack, BlockHitResult hit) {
        if (onlyFood.get() && !stack.has(DataComponents.FOOD)) return false;
        BlockState state = MC.level.getBlockState(hit.getBlockPos());
        if (state.is(Blocks.ANVIL) || state.is(Blocks.CHIPPED_ANVIL) || state.is(Blocks.DAMAGED_ANVIL)) return true;
        return state.hasBlockEntity() && !(state.getBlock() instanceof BedBlock);
    }

    private static boolean usable(ItemStack stack) {
        return stack.has(DataComponents.FOOD) || stack.getItem() instanceof EnderpearlItem
                || stack.getItem() instanceof ProjectileItem || stack.getItem() instanceof ProjectileWeaponItem;
    }

    private static InteractionHand usableHand(LocalPlayer player) {
        return usable(player.getMainHandItem()) || !usable(player.getOffhandItem()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
    }

    private static Input withShift(Input keys, boolean shift) {
        return new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), shift, keys.sprint());
    }
}
