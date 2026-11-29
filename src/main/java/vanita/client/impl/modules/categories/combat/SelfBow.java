package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import vanita.client.impl.event.events.UpdateEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class SelfBow extends Module {

    public enum AimMode { Rotate, Packet }

    public static SelfBow INSTANCE;

    public final EnumSetting<AimMode> mode = enm("Mode", "How to aim upwards: Rotate changes client pitch, Packet spoofs packet", AimMode.Rotate);
    public final NumberSetting chargeTicks = num("ChargeTicks", "Ticks to charge the bow for upward drop", 1, 10, 3, 1);
    public final NumberSetting delay = num("Delay", "Ticks between shots", 0, 40, 10, 1);
    public final BooleanSetting swapBack = bool("SwapBack", "Swaps back to previous item after firing", true);
    public final BooleanSetting speedBuff = bool("SpeedBuff", "Only shoots if you lack Speed effect", true);
    public final BooleanSetting strengthBuff = bool("StrengthBuff", "Only shoots if you lack Strength effect", false);
    public final BooleanSetting autoDisable = bool("AutoDisable", "Automatically disables after shooting a buff arrow", false);

    private int pullingTicks = 0;
    private int cooldownTicks = 0;
    private int originalSlot = -1;
    private boolean activeShooting = false;

    public SelfBow() {
        super("SelfBow", "Shoots buff arrows straight up to hit and buff yourself", Category.COMBAT);
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        pullingTicks = 0;
        cooldownTicks = 0;
        activeShooting = false;
        originalSlot = -1;
    }

    @Override
    public void onDisable() {
        if (activeShooting && MC.player != null) {
            MC.options.keyUse.setDown(false);
            if (swapBack.get() && originalSlot >= 0) {
                HotbarSwap.select(originalSlot);
            }
        }
        activeShooting = false;
        pullingTicks = 0;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.gameMode == null) return;

        if (cooldownTicks > 0) {
            cooldownTicks--;
            return;
        }

        // Check if player already has desired buffs
        if (speedBuff.get() && player.hasEffect(MobEffects.SPEED)) {
            var effect = player.getEffect(MobEffects.SPEED);
            if (effect != null && effect.getDuration() > 60) return;
        }
        if (strengthBuff.get() && player.hasEffect(MobEffects.STRENGTH)) {
            var effect = player.getEffect(MobEffects.STRENGTH);
            if (effect != null && effect.getDuration() > 60) return;
        }

        int bowSlot = findBowSlot(player);
        if (bowSlot == -1) return;

        if (!activeShooting) {
            originalSlot = player.getInventory().getSelectedSlot();
            if (bowSlot != originalSlot) {
                HotbarSwap.select(bowSlot);
            }
            activeShooting = true;
            pullingTicks = 0;
        }

        if (mode.get() == AimMode.Rotate) {
            AimArbiter.request(this, AimArbiter.ARROWS, player.getYRot(), -90.0f);
        }

        MC.options.keyUse.setDown(true);
        pullingTicks++;

        if (pullingTicks >= chargeTicks.getInt()) {
            // Release bow
            if (mode.get() == AimMode.Packet) {
                MC.getConnection().send(new ServerboundMovePlayerPacket.Rot(player.getYRot(), -90.0f, player.onGround(), player.horizontalCollision));
            }

            MC.getConnection().send(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM,
                    player.blockPosition(),
                    net.minecraft.core.Direction.DOWN
            ));

            MC.options.keyUse.setDown(false);
            activeShooting = false;
            pullingTicks = 0;
            cooldownTicks = delay.getInt();

            if (swapBack.get() && originalSlot >= 0 && originalSlot != bowSlot) {
                HotbarSwap.select(originalSlot);
            }

            if (autoDisable.get()) {
                disable();
            }
        }
    }

    private int findBowSlot(LocalPlayer player) {
        if (player.getMainHandItem().getItem() instanceof BowItem) {
            return player.getInventory().getSelectedSlot();
        }
        for (int i = 0; i < 9; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() instanceof BowItem) {
                return i;
            }
        }
        return -1;
    }
}

