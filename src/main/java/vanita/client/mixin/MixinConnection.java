package vanita.client.mixin;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import vanita.client.impl.event.Events;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.grim.GrimDuplicate;
import vanita.client.impl.grim.GrimFakeTick;
import vanita.client.impl.util.player.OnePositionPerTick;
import vanita.client.impl.util.player.PacketOrder;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public class MixinConnection {

    @Shadow
    @Final
    private PacketFlow receiving;

    /**
     * Only the client's own connections: in singleplayer the integrated server's connections live in the same JVM,
     * and holding or resending their clientbound packets through the client connection breaks the encoder.
     */
    private boolean vanita$clientSide() {
        return receiving == PacketFlow.CLIENTBOUND;
    }

    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
            at = @At("HEAD"), cancellable = true)
    private void vanita$onReceive(ChannelHandlerContext ctx, Packet<?> packet, CallbackInfo ci) {
        if (!vanita$clientSide()) return;
        // GrimDuplicate: a server teleport moves the position a duplicate would repeat.
        if (packet instanceof ClientboundPlayerPositionPacket) GrimDuplicate.onTeleport();
        if (Events.post(new PacketEvent.Receive(packet)).isCancelled()) {
            ci.cancel();
        }
    }

    /** PacketEvent.Send; a packet that is not cancelled then counts toward Grim's tick order (PacketOrder). */
    @Inject(method = "sendPacket", at = @At("HEAD"), cancellable = true)
    private void vanita$onSend(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        if (!vanita$clientSide()) return;
        // GrimFakeTick: the held tick has no ClientTickEnd either.
        if (GrimFakeTick.withholds() && packet instanceof ServerboundClientTickEndPacket) {
            ci.cancel();
            return;
        }
        // A 26.3 server kicks on a second position in one tick: it goes out as a Rot instead (OnePositionPerTick).
        Packet<?> allowed = OnePositionPerTick.filter(packet);
        if (allowed != packet) {
            ci.cancel();
            if (allowed != null) ((Connection) (Object) this).send(allowed);
            return;
        }
        if (Events.post(new PacketEvent.Send(packet)).isCancelled()) {
            ci.cancel();
            return;
        }
        // GrimDuplicate: the movement packet that really goes out is the one a duplicate repeats.
        if (packet instanceof ServerboundMovePlayerPacket move) GrimDuplicate.onMovementSent(move);
        PacketOrder.sent(packet);
    }
}