package vanita.client.impl.util.player;

import net.minecraft.core.BlockPos;

import java.lang.reflect.Method;

/**
 * Baritone, when it is installed next to the client; reached by reflection, so without it every call does nothing
 * (as Mio's NoopPathingController). ObstaclePasser paths with it and ElytraFly steps aside while it paths.
 */
public final class BaritoneBridge {
    private static boolean looked;
    private static Object provider;

    private BaritoneBridge() {}

    private static Object baritone() throws ReflectiveOperationException {
        if (!looked) {
            looked = true;
            try {
                provider = Class.forName("baritone.api.BaritoneAPI").getMethod("getProvider").invoke(null);
            } catch (ClassNotFoundException e) {
                provider = null;
            }
        }
        return provider == null ? null : provider.getClass().getMethod("getPrimaryBaritone").invoke(provider);
    }

    public static boolean available() {
        try {
            return baritone() != null;
        } catch (ReflectiveOperationException | LinkageError e) {
            return false;
        }
    }

    public static boolean isPathing() {
        try {
            Object baritone = baritone();
            if (baritone == null) return false;
            Object behavior = call(baritone, "getPathingBehavior");
            return (Boolean) call(behavior, "isPathing");
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            return false;
        }
    }

    public static void pathTo(BlockPos pos) {
        try {
            Object baritone = baritone();
            if (baritone == null) return;
            Object goal = Class.forName("baritone.api.pathing.goals.GoalBlock").getConstructor(BlockPos.class).newInstance(pos);
            Object process = call(baritone, "getCustomGoalProcess");
            Class<?> goalType = Class.forName("baritone.api.pathing.goals.Goal");
            process.getClass().getMethod("setGoalAndPath", goalType).invoke(process, goal);
        } catch (ReflectiveOperationException | LinkageError e) {
            // Without a usable Baritone there is no path.
        }
    }

    /** The block the current custom goal is, or null. */
    public static BlockPos goal() {
        try {
            Object baritone = baritone();
            if (baritone == null) return null;
            Object goal = call(call(baritone, "getCustomGoalProcess"), "getGoal");
            if (goal == null || !goal.getClass().getName().equals("baritone.api.pathing.goals.GoalBlock")) return null;
            return (BlockPos) call(goal, "getGoalPos");
        } catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
            return null;
        }
    }

    public static void cancelAll() {
        try {
            Object baritone = baritone();
            if (baritone == null) return;
            Object behavior = call(baritone, "getPathingBehavior");
            call(behavior, "cancelEverything");
            call(behavior, "forceCancel");
        } catch (ReflectiveOperationException | LinkageError e) {
            // Nothing to cancel.
        }
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        Method method = target.getClass().getMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }
}
