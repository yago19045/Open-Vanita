package vanita.client.impl.modules.categories.misc;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.Swings;

import java.util.Comparator;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class AutoFrameDupe extends Module {

    public enum DupeItem { Totem, Crystal, Gapple, Hand }
    public enum DupeMode { Packet, Fast }

    public static AutoFrameDupe INSTANCE;

    public final EnumSetting<DupeItem> item = enm("Item", "Target item to duplicate in PvP", DupeItem.Totem);
    public final EnumSetting<DupeMode> mode = enm("Mode", "Duplication packet transmission mode", DupeMode.Packet);
    public final BooleanSetting placeAtFeet = bool("PlaceAtFeet", "Automatically places item frame at your feet", true);
    public final NumberSetting delay = num("Delay", "Ticks between dupe cycles", 0, 10, 1, 1);
    public final NumberSetting range = num("Range", "Max reach to item frame", 1.0, 5.0, 3.5, 0.1);
    public final BooleanSetting silentSwap = bool("SilentSwap", "Silently swaps to item frame and dupe target", true);

    private int delayTimer = 0;

    public AutoFrameDupe() {
        super("AutoFrameDupe", "Automates frame dupe glitch in PvP to dupe totems, crystals and gapples", Category.MISC);
        INSTANCE = this;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.getConnection() == null) return;

        if (delayTimer > 0) {
            delayTimer--;
            return;
        }

        // 1. Find nearby ItemFrame
        double maxDistSq = range.getDouble() * range.getDouble();
        List<ItemFrame> frames = MC.level.getEntitiesOfClass(ItemFrame.class, player.getBoundingBox().inflate(range.getDouble()),
                frame -> frame.isAlive() && frame.distanceToSqr(player) <= maxDistSq);

        ItemFrame targetFrame = frames.stream()
                .min(Comparator.comparingDouble(player::distanceToSqr))
                .orElse(null);

        // 2. If no frame found, place one at feet
        if (targetFrame == null) {
            if (placeAtFeet.get()) {
                placeFrameAtFeet(player);
                delayTimer = 1;
            }
            return;
        }

        // 3. Perform frame dupe cycle
        int targetSlot = findTargetSlot(player);
        if (targetSlot == -1 && item.get() != DupeItem.Hand) return;

        int prevSlot = player.getInventory().getSelectedSlot();
        if (targetSlot >= 0 && targetSlot != prevSlot) {
            HotbarSwap.select(targetSlot);
        }

        try {
            // Interact / put item into frame
            MC.getConnection().send(new ServerboundInteractPacket(targetFrame.getId(), InteractionHand.MAIN_HAND, targetFrame.position(), player.isShiftKeyDown()));
            Swings.use(player, InteractionHand.MAIN_HAND);

            // Fast mode sends additional packet hit
            if (mode.get() == DupeMode.Fast) {
                MC.getConnection().send(new ServerboundInteractPacket(targetFrame.getId(), InteractionHand.MAIN_HAND, targetFrame.position(), player.isShiftKeyDown()));
            }

            // Immediately attack and break frame in same tick
            MC.getConnection().send(new ServerboundAttackPacket(targetFrame.getId()));
            Swings.attack(player);
        } finally {
            if (silentSwap.get() && targetSlot >= 0 && targetSlot != prevSlot) {
                HotbarSwap.select(prevSlot);
            }
        }

        delayTimer = delay.getInt();
    }

    private void placeFrameAtFeet(LocalPlayer player) {
        int frameSlot = findItemSlot(player, Items.ITEM_FRAME);
        if (frameSlot == -1) {
            frameSlot = findItemSlot(player, Items.GLOW_ITEM_FRAME);
        }
        if (frameSlot == -1) return;

        BlockPos feetPos = player.blockPosition().below();
        if (MC.level.getBlockState(feetPos).isAir()) return;

        int prevSlot = player.getInventory().getSelectedSlot();
        if (frameSlot != prevSlot) {
            HotbarSwap.select(frameSlot);
        }

        try {
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(feetPos).add(0, 0.5, 0), Direction.UP, feetPos, false);
            MC.getConnection().send(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, 0));
            Swings.use(player, InteractionHand.MAIN_HAND);
        } finally {
            if (silentSwap.get() && frameSlot != prevSlot) {
                HotbarSwap.select(prevSlot);
            }
        }
    }

    private int findTargetSlot(LocalPlayer player) {
        return switch (item.get()) {
            case Totem -> findItemSlot(player, Items.TOTEM_OF_UNDYING);
            case Crystal -> findItemSlot(player, Items.END_CRYSTAL);
            case Gapple -> {
                int enchanted = findItemSlot(player, Items.ENCHANTED_GOLDEN_APPLE);
                yield enchanted != -1 ? enchanted : findItemSlot(player, Items.GOLDEN_APPLE);
            }
            case Hand -> player.getInventory().getSelectedSlot();
        };
    }

    private int findItemSlot(LocalPlayer player, net.minecraft.world.item.Item targetItem) {
        if (player.getMainHandItem().is(targetItem)) {
            return player.getInventory().getSelectedSlot();
        }
        for (int i = 0; i < 9; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(targetItem)) return i;
        }
        return -1;
    }
}

