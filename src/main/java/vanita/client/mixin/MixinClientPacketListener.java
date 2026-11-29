package vanita.client.mixin;

import net.minecraft.client.ClientClockManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import vanita.client.impl.event.events.ChunkLoadEvent;
import vanita.client.impl.modules.categories.misc.NoRotate;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.EntityEvent;
import vanita.client.impl.modules.categories.movement.Velocity;
import vanita.client.impl.modules.categories.render.Ambience;
import vanita.client.impl.modules.categories.render.NoRender;
import vanita.client.impl.modules.categories.render.PopParticles;
import vanita.client.impl.util.player.LookTracker;
import vanita.client.impl.util.player.MoveUtil;
import vanita.client.impl.util.player.ServerRotations;

import java.util.Optional;

@Mixin(ClientPacketListener.class)
public abstract class MixinClientPacketListener {

    @Shadow
    private static boolean setValuesFromPositionPacket(PositionMoveRotation change, Set<Relative> relatives, Entity entity, boolean interpolate) {
        throw new AssertionError();
    }

    /** The view to put back once the teleport's reply is out, see {@link #vanita$noRotate}. Client thread. */
    @Unique
    private static boolean vanita$restoreView;
    @Unique
    private static float vanita$viewYaw;
    @Unique
    private static float vanita$viewPitch;

    /**
     * NoRotate: the teleport keeps your rotation (relative, plus nothing), so the reply carries it too. Without it the
     * view is still kept when the teleport's absolute rotation only repeats a silent one we sent (a setback, a pearl
     * landing after a module threw it looking down), so the camera does not jump there. That one is put back only
     * after the reply: the reply has to carry the server's rotation, or Grim sets you back right after every landing.
     */
    @Redirect(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;setValuesFromPositionPacket(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;Lnet/minecraft/world/entity/Entity;Z)Z"))
    private boolean vanita$noRotate(PositionMoveRotation change, Set<Relative> relatives, Entity entity, boolean interpolate) {
        boolean echo = !relatives.contains(Relative.Y_ROT) && !relatives.contains(Relative.X_ROT)
                && entity == Minecraft.getInstance().player && ServerRotations.echo(change.yRot(), change.xRot());
        if (!NoRotate.keepsRotation()) {
            vanita$restoreView = echo;
            vanita$viewYaw = entity.getYRot();
            vanita$viewPitch = entity.getXRot();
            return setValuesFromPositionPacket(change, relatives, entity, interpolate);
        }
        Set<Relative> kept = relatives.isEmpty() ? EnumSet.noneOf(Relative.class) : EnumSet.copyOf(relatives);
        kept.add(Relative.Y_ROT);
        kept.add(Relative.X_ROT);
        return setValuesFromPositionPacket(new PositionMoveRotation(change.position(), change.deltaMovement(), 0f, 0f), kept, entity, interpolate);
    }

    /** NoRotate: a bare server rotation is dropped. */
    @Inject(method = "handleRotatePlayer", at = @At("HEAD"), cancellable = true)
    private void vanita$noRotateLook(CallbackInfo ci) {
        if (NoRotate.keepsRotation()) ci.cancel();
    }

    /**
     * Ambience WorldTime: the server's game time is kept (setTimeFromServer), and so is every clock but the day clock
     * Ambience holds. That clock's update is kept aside for when WorldTime lets go of it.
     */
    @Redirect(method = "handleSetTime", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ClientClockManager;handleUpdates(JLjava/util/Map;)V"))
    private void vanita$ambienceTime(ClientClockManager clocks, long gameTime, Map<Holder<WorldClock>, ClockNetworkState> updates) {
        clocks.handleUpdates(gameTime, Ambience.clockUpdates(clocks, gameTime, updates));
    }

    /** ChunkLoadEvent, with the block entities in. TAIL is only reached on the client thread. */
    @Inject(method = "handleLevelChunkWithLight", at = @At("TAIL"))
    private void vanita$chunkLoad(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        LevelChunk chunk = level.getChunkSource().getChunk(packet.x(), packet.z(), false);
        if (chunk != null) Events.post(new ChunkLoadEvent(chunk));
    }

    /** MoveUtil: the server set the player's position. TAIL is only reached on the client thread. */
    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void vanita$setback(CallbackInfo ci) {
        MoveUtil.noteSetback();
    }

    /** LookTracker: the server set the player's rotation. TAIL is only reached on the client thread. */
    @Inject(method = {"handleMovePlayer", "handleRotatePlayer"}, at = @At("TAIL"))
    private void vanita$resyncLook(CallbackInfo ci) {
        Entity player = Minecraft.getInstance().player;
        if (vanita$restoreView && player != null) {
            player.setYRot(vanita$viewYaw);
            player.setXRot(vanita$viewPitch);
            player.yRotO = vanita$viewYaw;
            player.xRotO = vanita$viewPitch;
        }
        vanita$restoreView = false;
        LookTracker.resync(Minecraft.getInstance().player);
    }

    /** EntityEvent.Spawn: the entity is in the level now. TAIL is only reached on the client thread, bundles included. */
    @Inject(method = "handleAddEntity", at = @At("TAIL"))
    private void vanita$spawn(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Entity entity = level.getEntity(packet.getId());
        if (entity != null) Events.post(new EntityEvent.Spawn(entity));
    }

    /** The explosion's own particle (the big cloud or emitter); sound and knockback stay. */
    @Redirect(method = "handleExplosion", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private void vanita$noExplosionParticle(ClientLevel level, ParticleOptions particle, double x, double y, double z, double dx, double dy, double dz) {
        if (NoRender.hides(m -> m.explosions)) return;
        level.addParticle(particle, x, y, z, dx, dy, dz);
    }

    /** The smoke and dust puffs the explosion scatters over the next ticks. */
    @Redirect(method = "handleExplosion", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;trackExplosionEffects(Lnet/minecraft/world/phys/Vec3;FILnet/minecraft/util/random/WeightedList;)V"))
    private void vanita$noExplosionEffects(ClientLevel level, Vec3 center, float radius, int blockCount, WeightedList<?> particles) {
        if (NoRender.hides(m -> m.explosions)) return;
        trackEffects(level, center, radius, blockCount, particles);
    }

    /** A pop's totem particles, while PopParticles draws its own; the sound and your totem animation stay. */
    @Redirect(method = "handleEntityEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/ParticleEngine;createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;I)V"))
    private void vanita$noTotemParticles(ParticleEngine engine, Entity entity, ParticleOptions particle, int lifetime) {
        if (PopParticles.hidesVanilla()) return;
        engine.createTrackingEmitter(entity, particle, lifetime);
    }

    /** Knockback reaches the local player here, on the client thread, whether it came alone or in a bundle. */
    @Redirect(method = "handleSetEntityMotion", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;lerpMotion(Lnet/minecraft/world/phys/Vec3;)V"))
    private void vanita$velocity(Entity entity, Vec3 movement) {
        if (entity == Minecraft.getInstance().player) {
            movement = Velocity.filter(movement);
            if (movement == null) return;
        }
        entity.lerpMotion(movement);
    }

    /** Velocity Explosions: the explosion's push on the local player, scaled or dropped (an empty Optional). */
    @Redirect(method = "handleExplosion", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;playerKnockback()Ljava/util/Optional;"))
    private Optional<Vec3> vanita$velocityExplosion(ClientboundExplodePacket packet) {
        return packet.playerKnockback().map(Velocity::filterExplosion);
    }

    /** After the thread hop, so Velocity sees the hit in order with the knockback that follows it. */
    @Inject(method = "handleHurtAnimation", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void vanita$velocityHurt(ClientboundHurtAnimationPacket packet, CallbackInfo ci) {
        Velocity.onHurt(packet.id());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void trackEffects(ClientLevel level, Vec3 center, float radius, int blockCount, WeightedList particles) {
        level.trackExplosionEffects(center, radius, blockCount, particles);
    }
}
