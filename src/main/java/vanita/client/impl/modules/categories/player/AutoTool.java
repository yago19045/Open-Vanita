package vanita.client.impl.modules.categories.player;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.block.state.BlockState;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Mio's AutoTool: while you mine, holds the hotbar item that breaks the block fastest. */
@AutoService(Module.class)
public class AutoTool extends Module {
    public final BooleanSetting swapBack = bool("SwapBack", "Goes back to the slot you had once you stop mining", false);

    private int previous;
    private boolean swapped;

    public AutoTool() {
        super("AutoTool", "Equips the best tool for the block you mine", Category.PLAYER);
    }

    @Override
    public void onEnable() {
        swapped = false;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) return;
        Inventory inventory = player.getInventory();
        if (!MC.gameMode.isDestroying() || !MC.options.keyAttack.isDown()) {
            if (!swapBack.get()) return;
            if (swapped) inventory.setSelectedSlot(previous);
            else previous = inventory.getSelectedSlot();
            swapped = false;
            return;
        }
        swapped = true;
        BlockPos pos = ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$destroyPos();
        BlockState state = MC.level.getBlockState(pos);
        int best = inventory.getSelectedSlot();
        float bestSpeed = inventory.getItem(best).getDestroySpeed(state);
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            float speed = inventory.getItem(i).getDestroySpeed(state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                best = i;
            }
        }
        inventory.setSelectedSlot(best);
    }
}
