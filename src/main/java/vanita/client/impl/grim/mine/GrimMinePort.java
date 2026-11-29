package vanita.client.impl.grim.mine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** What GrimMineCore needs from the game: GrimSpeedmine answers with the real world, the tests with a fake. */
public interface GrimMinePort {
    boolean air(BlockPos pos);

    /** Bedrock and the like: destroy speed below zero. */
    boolean unbreakable(BlockPos pos);

    /** Whether Speedmine may mine this block at all (not fire, not a bed). */
    boolean selected(BlockPos pos);

    /** The Grim-allowed face nearest the eye, with the block's centre within range; null when there is none. */
    Direction face(BlockPos pos);

    /** The slot to mine with: Hotbar 0-8 or, with SwapAction Inventory, 0-35; -1 when nothing beats the hand. */
    int bestTool(BlockPos pos);

    /** The item in that slot is the one the server has in hand. */
    boolean toolInHand(int slot);

    /**
     * Progress per tick on the block with the item in that slot (-1 for the hand), as if on the ground or not. Both
     * keep the real water penalty; the core uses grounded = true as the server-side cap.
     */
    float perTick(BlockPos pos, int slot, boolean grounded);

    boolean onGround();

    /** Another module wants the block left standing for now (Penetrate's fill block): no STOP and no instant START. */
    default boolean held(BlockPos pos) {
        return false;
    }

    boolean fallFlying();

    boolean usingItem();

    /** START at the block, sequenced. */
    void start(BlockPos pos, Direction face);

    /** START at (0, -999, 0) UP, sequenced: Hachimi's fake start after each real one. */
    void fakeStart();

    /** STOP at the block, sequenced. */
    void stop(BlockPos pos, Direction face);

    /** Swaps that slot in, sends STOP, swaps back. False, sending nothing, when the swap cannot happen now. */
    boolean stopWith(int slot, BlockPos pos, Direction face);

    /** Puts that slot in the server's hand and keeps it there until release. False when it cannot now. */
    boolean hold(int slot);

    void release();

    long now();

    /** The sequence of the last sequenced packet sent. */
    int sequence();

    /** Whether the server has acknowledged that sequence: the block updates it caused came before the ack. */
    boolean answered(int sequence);
}
