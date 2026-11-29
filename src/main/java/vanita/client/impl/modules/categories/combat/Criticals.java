package vanita.client.impl.modules.categories.combat;

import com.google.auto.service.AutoService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.Displayable;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.util.combat.EntityIds;
import vanita.client.impl.util.player.AimArbiter;
import vanita.client.impl.util.player.CritMath;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Turns hits into critical ones: right before the attack packet leaves, a few movement packets tell the server the
 * player is off the ground and falling, which is what a crit needs.
 */
@AutoService(Module.class)
public class Criticals extends Module {
    private static Criticals INSTANCE;

    /** 2b2t: how far in from the sides of the body the feet are checked for a block. */
    private static final double FEET_INSET = 0.0625;
    /** 2b2t: how far above the feet that check looks. */
    private static final double FEET_PROBE = 0.1;

    public enum Mode implements Displayable {
        Packet("Packet"), NCP("NCP"), Grim("Grim"), Strict("2b2t");

        private final String display;

        Mode(String display) {
            this.display = display;
        }

        @Override
        public String getDisplayName() {
            return display;
        }
    }

    public final EnumSetting<Mode> mode = enm("Mode", "Packet: a tiny hop. NCP: a hop NoCheatPlus accepts. Grim: a hair under the feet, also in the air. 2b2t: only with the feet inside a block", Mode.Packet);
    public final BooleanSetting pauseOnMove = bool("PauseOnMove", "Skips the crit while you walk", () -> this.mode.get() != Mode.Strict, false);

    public Criticals() {
        super("Criticals", "Turns your hits into critical ones", Category.COMBAT);
        INSTANCE = this;
        listen(PacketEvent.Send.class, this::onSend);
    }

    /** KillAura: in Grim mode a hit crits anywhere, so there is no point waiting for the fall. */
    public static boolean grim() {
        Criticals module = INSTANCE;
        return module != null && module.isEnabled() && module.mode.get() == Mode.Grim;
    }

    /** Before the attack packet is sent: the hop goes out first, so the server reads it before the hit. */
    private void onSend(PacketEvent.Send event) {
        if (!EntityIds.isAttackPacket(event.packet())) return;
        LocalPlayer player = MC.player;
        if (player == null || MC.level == null || MC.getConnection() == null) return;
        Entity target = MC.level.getEntity(((ServerboundAttackPacket) event.packet()).entityId());
        if (target == null || !target.isAlive() || target instanceof EndCrystal || !canCrit(player)) return;
        if (!event.isCancelled()) hop(player);
        MC.execute(() -> {
            if (MC.player != null) MC.player.crit(target);
        });
    }

    private boolean canCrit(LocalPlayer player) {
        boolean moving = player.zza != 0f || player.xxa != 0f;
        if ((pauseOnMove.get() || mode.get() == Mode.Strict) && moving) return false;
        return switch (mode.get()) {
            case Strict -> player.onGround() && feetInBlock(player);
            case Grim -> !player.onGround() || onSolidGround(player);
            default -> onSolidGround(player);
        };
    }

    private static boolean onSolidGround(LocalPlayer player) {
        return player.onGround() && player.verticalCollision && !player.isInLava() && !player.isInWater();
    }

    private void hop(LocalPlayer player) {
        // The aim this tick's movement packet carries, so the packets do not snap the rotation away from it.
        float yaw = AimArbiter.yaw(player.getYRot());
        float pitch = AimArbiter.pitch(player.getXRot());
        switch (mode.get()) {
            case NCP -> send(player, inCobweb(player) ? CritMath.NCP_WEB : CritMath.NCP);
            // A hair under the feet stays inside Grim's duplicate threshold: no landing, which would cost a tick.
            case Grim -> send(player, CritMath.GRIM, yaw, pitch);
            case Strict -> {
                float[] pitches = CritMath.strictPitches(pitch);
                send(player, CritMath.STRICT[0], yaw, pitches[0]);
                send(player, CritMath.STRICT[1], yaw, pitches[1]);
                land(player, yaw, pitch);
            }
            default -> send(player, CritMath.PACKET);
        }
    }

    private static void send(LocalPlayer player, double[] offsets) {
        for (double offset : offsets) {
            MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(player.getX(), player.getY() + offset, player.getZ(), false, false));
        }
        if (CritMath.needsLanding(offsets)) {
            MC.getConnection().send(new ServerboundMovePlayerPacket.Pos(player.getX(), player.getY(), player.getZ(), player.onGround(), false));
        }
    }

    /**
     * Back to the real position, on the ground: otherwise the server keeps the hop height (vanilla's yLast never saw it,
     * so it sends no position while standing still) and the GrimDuplicate silent rotation repeats it, a setback.
     */
    private static void land(LocalPlayer player, float yaw, float pitch) {
        MC.getConnection().send(new ServerboundMovePlayerPacket.PosRot(player.getX(), player.getY(), player.getZ(), yaw, pitch, player.onGround(), false));
    }

    private static void send(LocalPlayer player, double offset, float yaw, float pitch) {
        MC.getConnection().send(new ServerboundMovePlayerPacket.PosRot(player.getX(), player.getY() + offset, player.getZ(), yaw, pitch, false, false));
    }

    private static boolean inCobweb(LocalPlayer player) {
        return MC.level.getBlockStates(player.getBoundingBox()).anyMatch(state -> state.is(Blocks.COBWEB));
    }

    /** 2b2t: the feet are inside a block with a collision shape, a slab, snow, soul sand or a phase. */
    private static boolean feetInBlock(LocalPlayer player) {
        AABB body = player.getBoundingBox();
        double y = player.getY() + FEET_PROBE;
        AABB feet = new AABB(body.minX + FEET_INSET, y, body.minZ + FEET_INSET, body.maxX - FEET_INSET, y, body.maxZ - FEET_INSET);
        return BlockPos.betweenClosedStream(feet)
                .anyMatch(pos -> !MC.level.getBlockState(pos).getCollisionShape(MC.level, pos).isEmpty());
    }

    @Override
    public String getInfo() {
        return mode.get().name();
    }
}
