package vanita.client.impl.util.render.chams;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import vanita.client.impl.modules.categories.render.Chams;
import vanita.client.impl.util.log.Log;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Chams Pop: a frozen copy of a player's render state from the frame a totem pops (or, with Death, the player dies),
 * moving Motion blocks and fading for Time seconds. The packet arrives on the network thread; everything else runs on the client thread.
 */
public final class PopGhosts {
    /** @param baseY the world y at the pop; the ghost rises from there */
    private record Ghost(EntityRenderState state, double baseY, boolean self) {
    }

    private static final ConcurrentLinkedQueue<ClientboundEntityEventPacket> PENDING = new ConcurrentLinkedQueue<>();
    private static final PopTimeline<Ghost> TIMELINE = new PopTimeline<>();
    /** Ghosts whose submit threw this pass; removed from the timeline after it. Client thread only. */
    private static final List<Ghost> FAILED = new ArrayList<>();
    /** Weak: the title screen must not keep the old world alive. */
    private static WeakReference<ClientLevel> lastLevel = new WeakReference<>(null);
    private static boolean loggedDrain;
    private static boolean loggedSubmit;

    private PopGhosts() {}

    /** Network thread: a totem pop (entity event 35) that may become a ghost. */
    public static void queue(ClientboundEntityEventPacket packet) {
        PENDING.add(packet);
    }

    /** Start of the level extraction (renderLevel, before extractVisibleEntities): this frame's pops become ghosts. A new world clears the old ghosts and pending pops. */
    public static void drain(float partialTick) {
        ClientLevel level = MC.level;
        if (level != lastLevel.get()) {
            TIMELINE.clear();
            PENDING.clear();
            lastLevel = new WeakReference<>(level);
        }
        if (level == null || !Chams.active()) {
            PENDING.clear();
            return;
        }
        try {
            ClientboundEntityEventPacket packet;
            while ((packet = PENDING.poll()) != null) {
                if (!(packet.getEntity(level) instanceof Player player)) continue;
                if (!Chams.INSTANCE.popAccepts(player)) continue;
                EntityRenderState state = MC.getEntityRenderDispatcher().extractEntity(player, partialTick);
                freeze(state);
                pose(state, Chams.INSTANCE);
                TIMELINE.add(new Ghost(state, state.y, player == MC.player), Util.getMillis());
            }
        } catch (Throwable t) {
            PENDING.clear();
            if (!loggedDrain) {
                loggedDrain = true;
                Log.error("Chams pop failed to capture a ghost", t);
            }
        }
    }

    /** Only the body is left: no nametag, score, shadow, fire, outline or leash. LogoutSpots freezes its models too. */
    public static void freeze(EntityRenderState state) {
        state.nameTag = null;
        if (state instanceof AvatarRenderState avatar) avatar.scoreText = null;
        state.shadowRadius = 0f;
        state.shadowPieces.clear();
        state.displayFireAnimation = false;
        state.outlineColor = EntityRenderState.NO_OUTLINE;
        state.leashStates = null;
    }

    /**
     * Mio's walking pose: Animate keeps the pop's stride, twice as far along; off stands the legs still. Boost
     * swings them wide at a random speed, from the start of the stride, with nothing in the hands.
     */
    private static void pose(EntityRenderState state, Chams chams) {
        if (!(state instanceof LivingEntityRenderState living)) return;
        if (!chams.popAnimate.get()) {
            living.walkAnimationPos = 0f;
            living.walkAnimationSpeed = 0f;
        } else if (chams.popBoost.get()) {
            living.walkAnimationSpeed = (float) (Math.random() * 0.8 + 0.2);
            living.walkAnimationPos = 0f;
            if (state instanceof ArmedEntityRenderState armed) {
                armed.rightHandItemState.clear();
                armed.leftHandItemState.clear();
            }
        } else {
            living.walkAnimationPos *= 2f;
        }
    }

    /**
     * Tail of submitEntities: every live ghost goes through the dispatcher like any entity, with the pop style.
     * {@code poseStack} is not used for ghosts: each gets its own, so a throwing one cannot leave the shared stack
     * pushed for the block entities. A ghost that throws leaves the timeline; the others still draw.
     */
    public static void submit(PoseStack poseStack, LevelRenderState levelState, SubmitNodeCollector collector) {
        if (TIMELINE.isEmpty() || !Chams.active()) return;
        try {
            Chams chams = Chams.INSTANCE;
            boolean firstPerson = !MC.gameRenderer.mainCamera().isDetached();
            Vec3 camera = levelState.cameraRenderState.pos;
            EntityRenderDispatcher dispatcher = MC.getEntityRenderDispatcher();
            double motion = chams.popMotion.getDouble();
            boolean ease = chams.popEase.get();
            TIMELINE.forEachAlive(Util.getMillis(), chams.popTime.getDouble(), (ghost, progress, alpha) -> {
                if (ghost.self() && firstPerson) return;
                float opacity = PopFade.opacity(progress, ease);
                ChamsStyle style = chams.popStyle(opacity);
                // Without a style the dispatcher would draw the plain vanilla body.
                if (style == null) return;
                EntityRenderState state = ghost.state();
                state.y = PopFade.y(ghost.baseY(), opacity, motion);
                ((ChamsHolder) state).vanita$setChams(style);
                try {
                    // Its own stack: a throwing renderer must not leave the level's shared one pushed.
                    dispatcher.submit(state, levelState.cameraRenderState,
                            state.x - camera.x, state.y - camera.y, state.z - camera.z, new PoseStack(), collector);
                } catch (Throwable t) {
                    FAILED.add(ghost);
                    logSubmit(t);
                }
            });
            for (Ghost ghost : FAILED) TIMELINE.remove(ghost);
        } catch (Throwable t) {
            logSubmit(t);
        } finally {
            FAILED.clear();
        }
    }

    private static void logSubmit(Throwable t) {
        if (loggedSubmit) return;
        loggedSubmit = true;
        Log.error("Chams pop failed to draw a ghost", t);
    }

    /** Module off: no ghost survives it. */
    public static void clear() {
        TIMELINE.clear();
        PENDING.clear();
    }
}
