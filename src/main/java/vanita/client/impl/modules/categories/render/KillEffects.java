package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class KillEffects extends Module {

    private static final Identifier POWDER_SNOW_OUTLINE = Identifier.fromNamespaceAndPath("minecraft", "textures/misc/powder_snow_outline.png");
    private static final Identifier LIGHTNING_BOLT_ID = Identifier.fromNamespaceAndPath("minecraft", "lightning_bolt");
    private static final AtomicInteger NEXT_LIGHTNING_ENTITY_ID = new AtomicInteger(-2000);

    public enum Mode { Lightning, Overlay, Both }

    public final EnumSetting<Mode> mode = enm("Mode", "The effect that will be rendered.", Mode.Both);

    public final BooleanSetting lightningOnKill = bool("Lightning Kill", "Spawn lightning bolt when a player dies near you.", true);
    public final BooleanSetting lightningOnDisconnect = bool("Lightning DC", "Spawn lightning bolt when a player disconnects near you.", true);
    public final NumberSetting killRange = num("Kill Range", "Range to detect player kills (in blocks).", 10, 100, 50);
    public final NumberSetting disconnectRange = num("Range", "Range to detect disconnects (1-10, in tens of blocks).", 1, 10, 6);
    public final NumberSetting thunderAmount = num("Thunders", "Amount of lightning bolts spawned.", 1, 5, 1);

    public final BooleanSetting overlayOnKill = bool("Overlay Kill", "Show freeze overlay when a player dies near you.", true);
    public final BooleanSetting overlayOnDisconnect = bool("Overlay DC", "Show freeze overlay when a player disconnects near you.", true);
    public final NumberSetting overlayDuration = num("Duration", "Duration of freeze overlay in seconds.", 1, 10, 3);
    public final NumberSetting overlayFadeDuration = num("Fade", "Fade duration of freeze overlay in seconds.", 0, 5, 2);
    public final NumberSetting overlayAlpha = num("Alpha", "Opacity of freeze overlay (0-10).", 0, 10, 8);
    public final BooleanSetting preview = bool("Preview", "Preview the freeze overlay.", false);

    private final Map<UUID, Vec3> lastPlayerPositions = new ConcurrentHashMap<>();
    private final Set<UUID> livingPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> recentDeaths = new ConcurrentHashMap<>();
    private static final long DEATH_SUPPRESSION_MS = 5000;

    private long freezeStartTime = 0;
    private boolean frostActive = false;

    public KillEffects() {
        super("KillEffects", "Renders certain effects on players when they die or disconnect.", Category.RENDER);
        listen(PacketEvent.Receive.class, this::onReceive);
    }

    @Override
    public void onEnable() {
        lastPlayerPositions.clear();
        livingPlayers.clear();
        recentDeaths.clear();
        freezeStartTime = 0;
        frostActive = false;
    }

    @Override
    public void onDisable() {
        frostActive = false;
        freezeStartTime = 0;
        lastPlayerPositions.clear();
        livingPlayers.clear();
        recentDeaths.clear();
    }

    private void onReceive(PacketEvent.Receive event) {
        if (event.packet() instanceof ClientboundEntityEventPacket packet) {
            if (packet.getEventId() == 3) { // Death status
                MC.execute(() -> handleDeath(packet));
            }
        } else if (event.packet() instanceof ClientboundPlayerInfoRemovePacket removePacket) {
            List<UUID> removed = removePacket.profileIds();
            if (removed != null && !removed.isEmpty()) {
                MC.execute(() -> handleDisconnect(removed));
            }
        }
    }

    private void handleDisconnect(List<UUID> removed) {
        if (!isEnabled() || MC.level == null || MC.player == null) return;
        for (UUID uuid : removed) {
            if (uuid.equals(MC.player.getUUID())) continue;
            Long deathTime = recentDeaths.remove(uuid);
            if (deathTime != null && System.currentTimeMillis() - deathTime <= DEATH_SUPPRESSION_MS) {
                lastPlayerPositions.remove(uuid);
                livingPlayers.remove(uuid);
                continue;
            }
            Vec3 lastPos = lastPlayerPositions.remove(uuid);
            livingPlayers.remove(uuid);
            if (lastPos != null) {
                double distance = Math.sqrt(MC.player.distanceToSqr(lastPos));
                if (distance <= disconnectRange.getInt() * 10.0) {
                    if ((mode.get() == Mode.Lightning || mode.get() == Mode.Both) && lightningOnDisconnect.get()) {
                        spawnLightning(lastPos);
                    }
                    if ((mode.get() == Mode.Overlay || mode.get() == Mode.Both) && overlayOnDisconnect.get()) {
                        startOverlay();
                    }
                }
            }
        }
    }

    private void handleDeath(ClientboundEntityEventPacket packet) {
        if (!isEnabled() || MC.level == null || MC.player == null) return;

        Entity entity = packet.getEntity(MC.level);
        if (entity instanceof Player player && player != MC.player) {
            triggerKill(player.position(), player.getUUID());
        }
    }

    private void triggerKill(Vec3 pos, UUID uuid) {
        if (!isEnabled() || MC.level == null || MC.player == null) return;

        long now = System.currentTimeMillis();
        Long prev = recentDeaths.put(uuid, now);
        if (prev != null && now - prev <= DEATH_SUPPRESSION_MS) {
            return;
        }

        double distance = Math.sqrt(MC.player.distanceToSqr(pos));
        if (distance <= killRange.getInt()) {
            if ((mode.get() == Mode.Lightning || mode.get() == Mode.Both) && lightningOnKill.get()) {
                spawnLightning(pos);
            }
            if ((mode.get() == Mode.Overlay || mode.get() == Mode.Both) && overlayOnKill.get()) {
                startOverlay();
            }
        }
    }

    @Override
    public void onTick() {
        if (MC.player == null || MC.level == null) return;

        for (Player player : MC.level.players()) {
            if (player == MC.player) continue;
            UUID uuid = player.getUUID();
            boolean isAlive = player.isAlive() && player.getHealth() > 0.0f && player.deathTime == 0;
            if (livingPlayers.contains(uuid) && !isAlive) {
                triggerKill(player.position(), uuid);
                livingPlayers.remove(uuid);
            } else if (isAlive) {
                livingPlayers.add(uuid);
                lastPlayerPositions.put(uuid, player.position());
            }
        }

        long now = System.currentTimeMillis();
        recentDeaths.entrySet().removeIf(entry -> now - entry.getValue() > DEATH_SUPPRESSION_MS);
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        boolean isPreview = preview.get();
        if (!frostActive && !isPreview) return;

        float factor = isPreview ? 1.0f : getOverlayFactor();
        if (factor <= 0.0f) {
            frostActive = false;
            return;
        }

        int maxAlpha = (overlayAlpha.getInt() * 255) / 10;
        int alpha = (int) (maxAlpha * factor);
        if (alpha <= 0) return;
        if (alpha > 255) alpha = 255;

        GuiGraphicsExtractor context = event.context();
        if (context == null) return;
        int width = context.guiWidth();
        int height = context.guiHeight();

        int packed = (alpha << 24) | 0x00FFFFFF;
        context.blit(RenderPipelines.GUI_TEXTURED, POWDER_SNOW_OUTLINE, 0, 0, 0.0f, 0.0f, width, height, width, height, packed);
    }

    private float getOverlayFactor() {
        long elapsed = System.currentTimeMillis() - freezeStartTime;
        long duration = overlayDuration.getInt() * 1000L;
        long fade = overlayFadeDuration.getInt() * 1000L;

        if (elapsed < 0) return 0.0f;
        if (elapsed < duration) return 1.0f;
        if (fade > 0 && elapsed < duration + fade) {
            long fadeElapsed = elapsed - duration;
            return 1.0f - ((float) fadeElapsed / (float) fade);
        }
        return 0.0f;
    }

    private void startOverlay() {
        frostActive = true;
        freezeStartTime = System.currentTimeMillis();
    }

    private void spawnLightning(Vec3 pos) {
        if (MC.level == null || MC.player == null) return;

        EntityType<? extends LightningBolt> lightningType = getLightningType();
        if (lightningType == null) return;
        int amount = Ambience.lightningBolts(thunderAmount.getInt());
        for (int i = 0; i < amount; i++) {
            LightningBolt lightning = new LightningBolt(lightningType, MC.level);
            lightning.setId(NEXT_LIGHTNING_ENTITY_ID.getAndDecrement());
            lightning.snapTo(pos.x, pos.y, pos.z);
            MC.level.addEntity(lightning);
        }

        MC.player.playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.3f, 1.0f);
    }

    @SuppressWarnings("unchecked")
    private static EntityType<? extends LightningBolt> getLightningType() {
        return BuiltInRegistries.ENTITY_TYPE.get(LIGHTNING_BOLT_ID)
                .map(holder -> (EntityType<? extends LightningBolt>) holder.value())
                .orElse(null);
    }
}
