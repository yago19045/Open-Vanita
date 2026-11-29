package vanita.client.impl.util.player;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;

import java.util.EnumSet;

/**
 * Grim's per-tick packet order flags, rebuilt from what the client really sent. Grim clears them at the tick packet
 * (CLIENT_TICK_END for 1.21.2+ clients on 1.21.2+ servers) and flags a slot change (PacketOrderE) or an offhand swap
 * (PacketOrderG, PacketOrderL) that follows certain actions in the same tick. Client thread only: the packets that
 * change the state are all sent from it.
 */
public final class PacketOrder {
    public enum Kind {
        ATTACK, INTERACT, USE, PLACE, DIG, RELEASE, SWAP_OFFHAND, DROP, PICK, SPRINT, SNEAK, OPEN_INVENTORY,
        LEAVE_BED, GLIDE, MOUNT_JUMP, CLICK, CLOSE
    }

    /** PacketOrderE: a held item change after one of these in the same tick is flagged. */
    private static final EnumSet<Kind> BLOCKS_SLOT_CHANGE = EnumSet.of(Kind.ATTACK, Kind.INTERACT, Kind.USE,
            Kind.PLACE, Kind.RELEASE, Kind.SPRINT, Kind.SNEAK, Kind.OPEN_INVENTORY, Kind.LEAVE_BED, Kind.GLIDE,
            Kind.MOUNT_JUMP);
    /** PacketOrderG and PacketOrderL: an offhand swap after one of these in the same tick is flagged. */
    private static final EnumSet<Kind> BLOCKS_OFFHAND_SWAP = EnumSet.of(Kind.ATTACK, Kind.INTERACT, Kind.USE,
            Kind.PLACE, Kind.RELEASE, Kind.PICK, Kind.DIG, Kind.DROP);

    private static final EnumSet<Kind> SENT = EnumSet.noneOf(Kind.class);
    /** The shift of the last input packet: the server turns a change into a sneak action. */
    private static boolean lastShift;
    private static long ticks;

    private PacketOrder() {}

    public static void mark(Kind kind) {
        SENT.add(kind);
    }

    /** The client tick end went out: Grim starts a new tick. */
    public static void tickEnd() {
        SENT.clear();
        ticks++;
    }

    /** How many ticks Grim has seen end: a packet sent once this has moved on is in Grim's next tick. */
    public static long ticks() {
        return ticks;
    }

    public static boolean has(Kind kind) {
        return SENT.contains(kind);
    }

    /** A held item change now would not be flagged. */
    public static boolean canChangeSlot() {
        return none(BLOCKS_SLOT_CHANGE);
    }

    /** An offhand swap now would not be flagged. */
    public static boolean canSwapOffhand() {
        return none(BLOCKS_OFFHAND_SWAP);
    }

    private static boolean none(EnumSet<Kind> kinds) {
        for (Kind kind : kinds) {
            if (SENT.contains(kind)) return false;
        }
        return true;
    }

    /** MixinConnection: a packet that really goes out (its PacketEvent.Send was not cancelled). */
    public static void sent(Packet<?> packet) {
        if (packet instanceof ServerboundMovePlayerPacket move && move.hasRotation()) ServerRotations.sent(move.getYRot(0f), move.getXRot(0f));
        if (packet instanceof ServerboundClientTickEndPacket) {
            tickEnd();
        } else if (packet instanceof ServerboundAttackPacket) {
            mark(Kind.ATTACK);
        } else if (packet instanceof ServerboundInteractPacket) {
            mark(Kind.INTERACT);
        } else if (packet instanceof ServerboundUseItemPacket use) {
            mark(Kind.USE);
            ServerRotations.sent(use.yRot(), use.xRot());
        } else if (packet instanceof ServerboundUseItemOnPacket) {
            mark(Kind.PLACE);
        } else if (packet instanceof ServerboundPickItemFromBlockPacket || packet instanceof ServerboundPickItemFromEntityPacket) {
            mark(Kind.PICK);
        } else if (packet instanceof ServerboundContainerClickPacket) {
            mark(Kind.CLICK);
            ClickBudget.sent();
        } else if (packet instanceof ServerboundContainerClosePacket) {
            mark(Kind.CLOSE);
        } else if (packet instanceof ServerboundPlayerActionPacket action) {
            switch (action.getAction()) {
                case START_DESTROY_BLOCK, ABORT_DESTROY_BLOCK, STOP_DESTROY_BLOCK -> mark(Kind.DIG);
                case RELEASE_USE_ITEM -> mark(Kind.RELEASE);
                case SWAP_ITEM_WITH_OFFHAND -> {
                    mark(Kind.SWAP_OFFHAND);
                    ClickBudget.sent();
                }
                case DROP_ITEM, DROP_ALL_ITEMS -> mark(Kind.DROP);
                case STAB -> mark(Kind.ATTACK);
            }
        } else if (packet instanceof ServerboundPlayerCommandPacket command) {
            switch (command.getAction()) {
                case START_SPRINTING, STOP_SPRINTING -> mark(Kind.SPRINT);
                case STOP_SLEEPING -> mark(Kind.LEAVE_BED);
                case START_FALL_FLYING -> mark(Kind.GLIDE);
                case START_RIDING_JUMP, STOP_RIDING_JUMP -> mark(Kind.MOUNT_JUMP);
                case OPEN_INVENTORY -> mark(Kind.OPEN_INVENTORY);
            }
        } else if (packet instanceof ServerboundPlayerInputPacket input) {
            boolean shift = input.input().shift();
            if (shift != lastShift) mark(Kind.SNEAK);
            lastShift = shift;
        }
    }
}
