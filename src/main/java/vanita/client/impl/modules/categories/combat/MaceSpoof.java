package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.util.player.MaceMath;
import vanita.client.impl.util.player.MaceUtil;
import vanita.client.impl.util.render.LineRenderer;

import java.awt.Color;
import java.util.Locale;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/** Hits with the mace when you are falling anyway and someone is in range. Stands aside for AutoMace and a crystal to place. */
@AutoService(Module.class)
public class MaceSpoof extends Module {
    private static MaceSpoof INSTANCE;

    private static final float SMASH_FALL = 1.5f;

    public final NumberSetting range = num("Range", "Reach for the hit", 0.5, 6, 3, 0.1, null, null).withSuffix("b");
    public final NumberSetting minDamage = num("MinDamage", "Hits only for at least this", 1, 36, 4, 0.5, null, null);
    public final BooleanSetting waitForMax = bool("WaitForMax", "Holds the hit for the last tick in range", true);
    public final BooleanSetting hitDelay = bool("HitDelay", "Waits for the attack cooldown", false);
    public final BooleanSetting multitask = bool("Multitask", "Also hits while using an item", false);
    public final EnumSetting<MaceUtil.Swap> swap = enm("Swap", "How the mace gets to the hand", MaceUtil.Swap.Silent);
    public final BooleanSetting rotate = bool("Rotate", "Aims the hit", true);
    public final BooleanSetting swing = bool("Swing", "Swings the hand", true);
    public final BooleanSetting render = bool("Render", "Outlines the target", true);
    public final ColorSetting color = color("Color", "Outline colour", render::get, new Color(189, 153, 255, 200), true);

    private double lastY = Double.NaN;
    private float fall;
    private Entity currentTarget;
    private String info;

    public MaceSpoof() {
        super("MaceSpoof", "Hits with the mace during a good fall", Category.COMBAT);
        INSTANCE = this;
    }

    @Override
    public void onEnable() {
        resetFall();
        currentTarget = null;
        info = null;
    }

    @Override
    public void onDisable() {
        resetFall();
        currentTarget = null;
        info = null;
    }

    /** MixinLocalPlayer, LocalPlayer.tick HEAD. */
    public static void preTick() {
        MaceSpoof module = INSTANCE;
        if (module != null && module.isEnabled()) module.tick();
    }

    private void resetFall() {
        lastY = Double.NaN;
        fall = 0f;
    }

    private void trackFall(LocalPlayer player) {
        double y = player.getY();
        if (player.onGround() || player.isInWater() || player.isUnderWater() || player.onClimbable() || player.isFallFlying()
                || player.getAbilities().flying || Double.isNaN(lastY)) {
            fall = 0f;
        } else if (y < lastY) {
            fall += (float) (lastY - y);
        }
        lastY = y;
    }

    private void tick() {
        LocalPlayer player = MC.player;
        info = null;
        currentTarget = null;
        if (player == null || MC.level == null || MC.gameMode == null || player.isDeadOrDying() || player.isSpectator() || MC.gui.screen() instanceof AbstractContainerScreen) return;
        trackFall(player);
        if (AutoMace.enabledNow() || fall <= SMASH_FALL || AutoCrystal.hasPlace()) return;
        if (!multitask.get() && player.isUsingItem()) return;
        MaceUtil.Weapon mace = MaceUtil.find(player, MaceUtil::isMace, swap.get());
        if (mace == null) return;
        float damage = MaceMath.smashDamage(fall, MaceUtil.level(mace.stack(), Enchantments.DENSITY));
        if (damage < minDamage.getFloat()) return;
        Entity target = findTarget(player);
        if (target == null) return;
        currentTarget = target;
        info = String.format(Locale.ROOT, "%.1f", damage);
        if (hitDelay.get() && player.getAttackStrengthScale(0f) < 1f) return;
        if (waitForMax.get() && !MaceUtil.lastChance(player, target, range.getDouble())) return;
        if (MaceUtil.strike(player, target, mace, swap.get(), rotate.get(), swing.get(), range.getDouble(), false)) {
            resetFall();
            info = null;
        }
    }

    private Entity findTarget(LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        Entity best = null;
        double bestDistance = range.getDouble();
        for (Entity entity : MC.level.entitiesForRendering()) {
            if (!AutoMace.valid(player, entity)) continue;
            double distance = MaceUtil.reach(eye, entity.getBoundingBox());
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = entity;
            }
        }
        return best;
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        Entity entity = currentTarget;
        if (!render.get() || entity == null || MC.player == null) return;
        float delta = event.getDelta();
        AABB box = entity.getBoundingBox().move(Mth.lerp(delta, entity.xOld, entity.getX()) - entity.getX(),
                Mth.lerp(delta, entity.yOld, entity.getY()) - entity.getY(), Mth.lerp(delta, entity.zOld, entity.getZ()) - entity.getZ());
        try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
            lines.box(box, color.get().getRGB(), 1.5f);
        }
    }

    @Override
    public String getInfo() {
        return info;
    }
}
