package vanita.client.impl.util.player;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.util.combat.EntityIds;
import vanita.client.impl.util.player.PacketOrder.Kind;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketOrderTest {
    /** Grim PacketOrderE: a held item change after these in the same tick is flagged. */
    private static final EnumSet<Kind> SLOT_BLOCKERS = EnumSet.of(Kind.ATTACK, Kind.INTERACT, Kind.USE, Kind.PLACE,
            Kind.RELEASE, Kind.SPRINT, Kind.SNEAK, Kind.OPEN_INVENTORY, Kind.LEAVE_BED, Kind.GLIDE, Kind.MOUNT_JUMP);
    /** Grim PacketOrderG and PacketOrderL: an offhand swap after these in the same tick is flagged. */
    private static final EnumSet<Kind> OFFHAND_BLOCKERS = EnumSet.of(Kind.ATTACK, Kind.INTERACT, Kind.USE, Kind.PLACE,
            Kind.RELEASE, Kind.PICK, Kind.DIG, Kind.DROP);

    @BeforeEach
    void freshTick() {
        PacketOrder.tickEnd();
    }

    @Test
    void aFreshTickAllowsBoth() {
        assertTrue(PacketOrder.canChangeSlot());
        assertTrue(PacketOrder.canSwapOffhand());
    }

    @Test
    void eachKindBlocksExactlyGrimsRules() {
        for (Kind kind : Kind.values()) {
            PacketOrder.tickEnd();
            PacketOrder.mark(kind);
            assertTrue(PacketOrder.has(kind), kind.name());
            assertEquals(!SLOT_BLOCKERS.contains(kind), PacketOrder.canChangeSlot(), kind + " slot change");
            assertEquals(!OFFHAND_BLOCKERS.contains(kind), PacketOrder.canSwapOffhand(), kind + " offhand swap");
        }
    }

    @Test
    void clicksAndOffhandSwapsLeaveTheSlotFree() {
        PacketOrder.mark(Kind.CLICK);
        PacketOrder.mark(Kind.SWAP_OFFHAND);
        PacketOrder.mark(Kind.CLOSE);
        assertTrue(PacketOrder.canChangeSlot());
        assertTrue(PacketOrder.canSwapOffhand());
    }

    @Test
    void aDropBlocksTheOffhandSwapButNotTheSlot() {
        PacketOrder.mark(Kind.DROP);
        assertFalse(PacketOrder.canSwapOffhand());
        assertTrue(PacketOrder.canChangeSlot());
    }

    @Test
    void aUseBlocksBoth() {
        PacketOrder.mark(Kind.USE);
        assertFalse(PacketOrder.canChangeSlot());
        assertFalse(PacketOrder.canSwapOffhand());
    }

    /** An interact packet, at a point on the entity or not (26.3 has one interact packet for both). */
    private static ServerboundInteractPacket interaction(boolean at) {
        return new ServerboundInteractPacket(5, InteractionHand.MAIN_HAND, at ? new Vec3(0, 1, 0) : Vec3.ZERO, false);
    }

    @Test
    void sentTellsAnAttackFromAnInteraction() {
        PacketOrder.sent(EntityIds.attackPacket(5));
        assertTrue(PacketOrder.has(Kind.ATTACK));
        assertFalse(PacketOrder.has(Kind.INTERACT));

        PacketOrder.tickEnd();
        PacketOrder.sent(interaction(false));
        assertTrue(PacketOrder.has(Kind.INTERACT));
        assertFalse(PacketOrder.has(Kind.ATTACK));

        PacketOrder.tickEnd();
        PacketOrder.sent(interaction(true));
        assertTrue(PacketOrder.has(Kind.INTERACT));
        assertFalse(PacketOrder.has(Kind.ATTACK));
    }

    @Test
    void tickEndClearsEverything() {
        for (Kind kind : Kind.values()) PacketOrder.mark(kind);
        PacketOrder.tickEnd();
        for (Kind kind : Kind.values()) assertFalse(PacketOrder.has(kind), kind.name());
        assertTrue(PacketOrder.canChangeSlot());
        assertTrue(PacketOrder.canSwapOffhand());
    }
}
