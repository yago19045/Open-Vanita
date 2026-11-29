package vanita.client.impl.modules.categories.player;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The boxes Speedmine draws: one per block it has progress on. A box shows while its progress is updated; 100 ms after
 * the last update it goes at once, or with Fade fades out over 500 ms. One faded box is dropped per frame.
 */
final class SpeedmineRender {
    private static final long HOLD_MS = 100L;
    private static final long FADE_MS = 500L;

    private final Speedmine module;
    private final Map<BlockPos, State> states = new HashMap<>();

    SpeedmineRender(Speedmine module) {
        this.module = module;
    }

    void remove(BlockPos pos) {
        states.remove(pos);
    }

    void setProgress(BlockPos pos, float progress) {
        states.computeIfAbsent(pos, p -> new State(p, progress)).setProgress(progress);
    }

    /** Sets it twice, so the previous progress equals it too and the box does not lerp. */
    void setProgressTwice(BlockPos pos, float progress) {
        State state = states.computeIfAbsent(pos, p -> new State(p, progress));
        state.setProgress(progress);
        state.setProgress(progress);
    }

    void clear() {
        states.clear();
    }

    /** Once per tick, before the progress moves: the lerp starts from here. */
    void snapshot() {
        states.values().forEach(State::snapshot);
    }

    void render(Render3DEvent event) {
        BlockPos faded = null;
        for (Iterator<State> it = states.values().iterator(); it.hasNext(); ) {
            State state = it.next();
            state.render(event);
            if (state.fadedOut()) faded = state.pos;
        }
        if (faded != null) states.remove(faded);
    }

    private final class State {
        private final BlockPos pos;
        private final Fade fade = new Fade();
        private AABB lastBounds;
        private long lastUpdate = -1L;
        private float progress;
        private float previous;

        private State(BlockPos pos, float progress) {
            this.pos = pos;
            this.progress = progress;
            this.previous = progress;
            fade.set(1f);
        }

        private void snapshot() {
            previous = progress;
        }

        private void setProgress(float value) {
            value = Mth.clamp(value, 0f, 1f);
            lastUpdate = System.currentTimeMillis();
            previous = Math.min(progress, value);
            progress = value;
        }

        private boolean fadedOut() {
            return fade.value() == 0f;
        }

        private void render(Render3DEvent event) {
            if (System.currentTimeMillis() - lastUpdate <= HOLD_MS) {
                fade.set(1f);
            } else if (!module.fade.get()) {
                fade.set(0f);
            } else {
                fade.target(0f, FADE_MS);
            }
            boolean instant = module.rebreak.get() == Speedmine.RebreakChoice.Instant;
            if (empty() && !(instant && module.air.get()) && !module.fade.get()) return;
            BlockState blockState = MC.level.getBlockState(pos);
            VoxelShape shape = blockState.getShape(MC.level, pos);
            if (!shape.isEmpty()) lastBounds = shape.bounds();
            float shown = Mth.clamp(Mth.lerp(event.getDelta(), previous, progress), 0f, 1f);
            float opacity = fade.value();
            int[] colors = module.boxColors(shown);
            AABB box = bounds(blockState, shape, shown);
            try (FillRenderer fills = FillRenderer.begin(event.getMatrix())) {
                fills.box(box, withOpacity(colors[0], opacity));
            }
            try (LineRenderer lines = LineRenderer.begin(event.getMatrix())) {
                lines.box(box, withOpacity(colors[1], opacity), module.lineWidth.getFloat());
            }
        }

        private AABB bounds(BlockState blockState, VoxelShape shape, float shown) {
            AABB box = new AABB(BlockPos.ZERO);
            if (blockState.isAir()) {
                if (lastBounds != null) box = lastBounds;
                return box.move(pos);
            }
            if (!shape.isEmpty()) box = shape.bounds();
            return module.renderMode.get().bounds(box.move(pos), shown);
        }

        private boolean empty() {
            return MC.level.getBlockState(pos).getShape(MC.level, pos).isEmpty() || !Speedmine.canMine(pos);
        }
    }

    private static int withOpacity(int argb, float opacity) {
        int alpha = (int) ((argb >>> 24) * opacity);
        return (alpha << 24) | (argb & 0xFFFFFF);
    }

    /** A value moving linearly to its target. */
    private static final class Fade {
        private float start;
        private float target;
        private long end;
        private long duration;

        float value() {
            long now = System.currentTimeMillis();
            if (now > end) return target;
            float remaining = (float) (end - now) / (float) Math.max(duration, 1L);
            float done = 1f - Mth.clamp(remaining, 0f, 1f);
            return done * (target - start) + start;
        }

        void set(float value) {
            target(value, 0L);
        }

        void target(float value, long ms) {
            if (target != value) {
                start = value();
                target = value;
                end = System.currentTimeMillis() + ms;
                duration = ms;
            }
        }
    }
}
