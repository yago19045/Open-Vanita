package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.event.events.MotionEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.combat.EntityIds;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.HotbarSwap;
import vanita.client.impl.util.player.Swings;
import vanita.client.mixin.MultiPlayerGameModeAccessor;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Burrow (Mio's SelfFill): a block in your own feet. Right before the movement packet it fakes a jump with four
 * position packets, places the block under where it says you are, then sends a position far enough away that the
 * server pulls you back into the block.
 */
@AutoService(Module.class)
public class SelfFill extends Module {
    public enum Mode { Any, Whitelist, Blacklist }

    /**
     * The fake jump: heights over the feet the server is told about, in order. Vanilla's jump arc to the tick, as Future
     * sends it (fight log: 0.42, 0.75, 1.00, 1.17, 1.25), so a movement-predicting anticheat sees a real jump; the
     * last one needs the third block over the spot free (the head goes 0.05 into it).
     */
    static final double[] JUMP = {0.41999998688698, 0.7531999805212, 1.00133597911214, 1.16610926093821, 1.24918707874468};
    /**
     * After the click, the positions the server refuses and pulls you back from into the block, as Future sends them
     * (fight log: 1.315 then 2.485 over the feet, a 1.17 rise in one packet; the setback lands on the feet). The old
     * scan sent the first open block from 8 under you, and on an arena over the void the server took y-8 and you died.
     */
    static final double[] LAG_BACK = {1.315, 2.485};
    /** A setback this far (squared) is a new position to stay at, not a lagback. */
    private static final double SETBACK_SQR = 9.0;

    public final EnumSetting<Mode> mode = enm("Mode", "Which blocks: any, only the Whitelist, or all but it", Mode.Whitelist);
    public final RegistryListSetting whitelist = blocks("Whitelist", "Blocks for Whitelist or Blacklist; an empty Whitelist is obsidian and ender chests");
    public final BooleanSetting rotate = bool("Rotate", "Looks down while placing", true);
    public final BooleanSetting persistent = bool("Persistent", "Stays on and burrows again whenever the block is gone", false);
    public final BooleanSetting jumpDisable = bool("JumpDisable", "Turns off when you go up", true).in(persistent);
    public final BooleanSetting attack = bool("Attack", "Hits a crystal in the spot first", true);
    public final BooleanSetting noLagBack = bool("NoLagBack", "Places normally and steps up onto the block instead of being pulled back in", false);

    /** The height you burrowed at; Persistent's JumpDisable turns off above it. */
    private volatile double baseY;
    /** NoLagBack: ticks until the client follows the server one block up. */
    private int stepUp;

    public SelfFill() {
        super("SelfFill", "Places a block inside you", Category.COMBAT);
        listen(MotionEvent.class, this::onMotion);
        listen(PacketEvent.Receive.class, this::onReceive);
    }

    @Override
    public void onEnable() {
        if (MC.player == null) {
            disable();
            return;
        }
        baseY = MC.player.getY();
        stepUp = 0;
    }

    @Override
    public void onTick() {
        LocalPlayer player = MC.player;
        if (player == null) return;
        if (stepUp > 0 && --stepUp == 0) player.setPos(player.getX(), player.getY() + 1.0, player.getZ());
        if (persistent.get() && jumpDisable.get() && player.getY() > baseY) disable();
    }

    /** Network thread: a far setback moves the base. */
    private void onReceive(PacketEvent.Receive event) {
        LocalPlayer player = MC.player;
        if (player != null && event.packet() instanceof ClientboundPlayerPositionPacket position
                && player.position().distanceToSqr(position.change().position()) > SETBACK_SQR) {
            baseY = position.change().position().y;
        }
    }

    private void onMotion(MotionEvent event) {
        LocalPlayer player = MC.player;
        if (!event.pre() || player == null || MC.level == null || MC.gameMode == null || player.isPassenger()) return;
        BlockPos pos = BlockPos.containing(player.getX(), Math.round(player.getY()), player.getZ());
        AABB spot = new AABB(pos);
        if (!MC.level.getEntitiesOfClass(Player.class, spot, other -> other != player).isEmpty()) return;
        BlockState state = MC.level.getBlockState(pos);
        if (!state.canBeReplaced() || !state.getFluidState().isEmpty() || !player.onGround()) return;
        if (attack.get() && hitCrystal(player, spot)) return;
        int slot = blockSlot(player);
        if (slot < 0) {
            ChatUtil.sendMessage(getName() + " is out of blocks!");
            disable();
            return;
        }
        Direction support = support(pos);
        if (support == null) return;
        // Room for the fake jump: the two blocks over the spot are free.
        if (!MC.level.getBlockState(pos.above()).canBeReplaced() || !MC.level.getBlockState(pos.above(2)).canBeReplaced()) return;
        place(player, pos, support, slot);
        if (rotate.get()) AimArbiter.request(this, AimArbiter.SELF_FILL, player.getYRot(), 90f);
        if (!persistent.get()) disable();
    }

    private void place(LocalPlayer player, BlockPos pos, Direction support, int slot) {
        Input sent = player.getLastSentInput();
        player.setShiftKeyDown(false);
        MC.getConnection().send(new ServerboundPlayerInputPacket(shift(sent, true)));
        int previous = player.getInventory().getSelectedSlot();
        HotbarSwap.select(slot);
        Block block = ((BlockItem) player.getInventory().getItem(slot).getItem()).getBlock();
        boolean solid = !block.defaultBlockState().getCollisionShape(MC.level, pos).isEmpty();
        if (solid) {
            int steps = jumpSteps(MC.level.getBlockState(pos.above(3)).getCollisionShape(MC.level, pos.above(3)).isEmpty());
            for (int i = 0; i < steps; i++) position(player, player.getY() + JUMP[i], false);
        }
        // With no box the client does not refuse the block for standing in it.
        AABB box = player.getBoundingBox();
        player.setBoundingBox(new AABB(0, 0, 0, 0, 0, 0));
        try {
            BlockPos neighbor = pos.relative(support);
            Direction face = support.getOpposite();
            Vec3 hit = hit(player, neighbor, face, solid && support == Direction.DOWN);
            if (MC.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, neighbor, false)).consumesAction()) {
                Swings.use(player, InteractionHand.MAIN_HAND);
            }
        } finally {
            player.setBoundingBox(box);
        }
        if (solid) {
            if (noLagBack.get()) {
                position(player, player.getY() + 1.0, true);
                stepUp = 1;
            } else {
                for (double up : LAG_BACK) position(player, player.getY() + up, false);
            }
        }
        HotbarSwap.select(previous);
        MC.getConnection().send(new ServerboundPlayerInputPacket(sent));
    }

    /** The jump packets to send: all of them, or the first four when a block sits three over the spot. */
    static int jumpSteps(boolean thirdBlockFree) {
        return thirdBlockFree ? JUMP.length : JUMP.length - 1;
    }

    /**
     * Where the click lands. The jump packets look straight down (pitch 90); from over the floor, the look ray meets the floor's top right under
     * you, so that is the point sent (Future sends the point its look ray really hits); the face centre told the
     * anticheat about a point the ray never reaches.
     */
    private static Vec3 hit(LocalPlayer player, BlockPos neighbor, Direction face, boolean straightDown) {
        if (straightDown) return new Vec3(player.getX(), neighbor.getY() + 1.0, player.getZ());
        return Vec3.atCenterOf(neighbor).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
    }

    private static void position(LocalPlayer player, double y, boolean onGround) {
        MC.getConnection().send(new ServerboundMovePlayerPacket.PosRot(player.getX(), y, player.getZ(), player.getYRot(), 90f,
                onGround, player.horizontalCollision));
    }

    /** A crystal in the spot: hit it and wait for the next tick. */
    private static boolean hitCrystal(LocalPlayer player, AABB spot) {
        for (EndCrystal crystal : MC.level.getEntitiesOfClass(EndCrystal.class, spot, Entity::isAlive)) {
            if (!player.isWithinAttackRange(player.getActiveItem(), crystal.getBoundingBox(), 0.0)) continue;
            ((MultiPlayerGameModeAccessor) MC.gameMode).vanita$syncSlot();
            MC.getConnection().send(EntityIds.attackPacket(crystal.getId()));
            Swings.attack(player);
            return true;
        }
        return false;
    }

    /** A solid neighbour to click, the floor first. */
    private static Direction support(BlockPos pos) {
        Direction[] order = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP};
        for (Direction dir : order) {
            if (!MC.level.getBlockState(pos.relative(dir)).canBeReplaced()) return dir;
        }
        return null;
    }

    private int blockSlot(LocalPlayer player) {
        for (int slot = 0; slot < 9; slot++) {
            if (allowed(player.getInventory().getItem(slot))) return slot;
        }
        return -1;
    }

    private boolean allowed(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) return false;
        Block block = item.getBlock();
        return switch (mode.get()) {
            case Any -> true;
            case Blacklist -> !whitelist.contains(block);
            case Whitelist -> whitelist.get().isEmpty() ? block == Blocks.OBSIDIAN || block == Blocks.ENDER_CHEST : whitelist.contains(block);
        };
    }

    private static Input shift(Input input, boolean shift) {
        return new Input(input.forward(), input.backward(), input.left(), input.right(), input.jump(), shift, input.sprint());
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
