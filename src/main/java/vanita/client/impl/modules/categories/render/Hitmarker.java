package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.SoundSetting;
import vanita.client.impl.util.render.RenderUtil;
import vanita.client.impl.util.sound.ClientSound;
import vanita.client.impl.util.sound.SoundPlayer;

import java.awt.Color;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Hitmarker extends Module {

    public static Hitmarker INSTANCE;

    public final NumberSetting length = num("Length", "Length of the hitmarker arms", 1.0f, 12.0f, 4.0f, 0.5f, null, null);
    public final NumberSetting gap = num("Gap", "Gap from the center", 0.5f, 8.0f, 2.5f, 0.5f, null, null);
    public final NumberSetting thickness = num("Thickness", "Thickness of the lines", 0.5f, 4.0f, 1.5f, 0.5f, null, null);
    public final NumberSetting duration = num("Duration", "How long the hitmarker stays visible", 0.1f, 2.0f, 0.5f, 0.05f, null, null).withSuffix("s");
    public final ColorSetting color = color("Color", "Hitmarker color", new Color(255, 255, 255, 255), true);

    public final BooleanSetting playSound = bool("Sound", "Play sound on hit", true);
    public final SoundSetting sound = register(new SoundSetting("SoundType", "Sound to play on hit", "OriginalSounds/hit")).in(playSound);
    public final NumberSetting volume = num("Volume", "Hit sound volume", 0, 100, 70, 5, null, null).withSuffix("%").in(playSound);

    public final GroupSetting targets = group("Targets");
    public final BooleanSetting players = bool("Players", "Trigger on players", true).in(targets);
    public final BooleanSetting monsters = bool("Monsters", "Trigger on hostile mobs", false).in(targets);
    public final BooleanSetting animals = bool("Animals", "Trigger on passive mobs", false).in(targets);
    public final BooleanSetting crystals = bool("Crystals", "Trigger on end crystals", false).in(targets);

    private long lastHitTime = -1;

    public Hitmarker() {
        super("Hitmarker", "Draws a hitmarker and plays sound when hitting entities", Category.RENDER);
        INSTANCE = this;
        listen(PacketEvent.Send.class, this::onSendPacket);
    }

    private void onSendPacket(PacketEvent.Send event) {
        if (MC.player == null || MC.level == null) return;
        if (event.packet() instanceof ServerboundAttackPacket attack) {
            try {
                Entity entity = MC.level.getEntity(attack.entityId());
                if (entity != null) trigger(entity);
            } catch (Exception ignored) {
            }
        }
    }

    public void trigger(Entity entity) {
        if (entity == null || (MC.player != null && entity == MC.player)) return;
        if (isEligible(entity)) {
            lastHitTime = System.currentTimeMillis();
            if (playSound.get()) {
                try {
                    ClientSound s = sound.getSound();
                    if (s != null) {
                        SoundPlayer.play(s, volume.getFloat() / 100f, false);
                    } else if (MC.player != null) {
                        MC.player.playSound(SoundEvents.ARROW_HIT_PLAYER, volume.getFloat() / 100f, 1.0f);
                    }
                } catch (Exception ignored) {
                }
            }
        }
    }

    public boolean isEligible(Entity entity) {
        if (entity instanceof Player && players.get()) return true;
        if (entity instanceof Enemy && monsters.get()) return true;
        if (entity instanceof Animal && animals.get()) return true;
        if (entity instanceof EndCrystal && crystals.get()) return true;
        return false;
    }

    public long getLastHitTime() {
        return lastHitTime;
    }

    public void setLastHitTime(long time) {
        this.lastHitTime = time;
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        if (lastHitTime < 0 || MC.player == null || MC.level == null) return;

        long elapsed = System.currentTimeMillis() - lastHitTime;
        long totalMs = (long) (duration.getFloat() * 1000f);
        if (elapsed >= totalMs) {
            lastHitTime = -1;
            return;
        }

        GuiGraphicsExtractor g = event.context();
        if (g == null) return;

        float alphaProgress = 1.0f - ((float) elapsed / (float) totalMs);
        Color base = color.get();
        int a = (int) (base.getAlpha() * alphaProgress);
        if (a <= 0) return;
        int argb = (a << 24) | (base.getRed() << 16) | (base.getGreen() << 8) | base.getBlue();

        float cx = MC.getWindow().getGuiScaledWidth() / 2f;
        float cy = MC.getWindow().getGuiScaledHeight() / 2f;

        float len = length.getFloat();
        float gDist = gap.getFloat();
        float thick = thickness.getFloat();
        float halfThick = Math.max(0.5f, thick / 2f);

        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        pose.rotate((float) Math.toRadians(45.0));

        // 4 diagonal arms around crosshair:
        RenderUtil.rect(g, -halfThick, -gDist - len, halfThick, -gDist, argb);
        RenderUtil.rect(g, -halfThick, gDist, halfThick, gDist + len, argb);
        RenderUtil.rect(g, -gDist - len, -halfThick, -gDist, halfThick, argb);
        RenderUtil.rect(g, gDist, -halfThick, gDist + len, halfThick, argb);

        pose.popMatrix();
    }
}
