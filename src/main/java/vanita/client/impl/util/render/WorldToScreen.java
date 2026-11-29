package vanita.client.impl.util.render;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Optional;

public final class WorldToScreen {

    private WorldToScreen() {}

    static Optional<Vector2f> project(
            Vector3f worldPos, Vector3f cameraPos,
            Matrix4f viewMatrix, Matrix4f projMatrix,
            int viewportWidth, int viewportHeight) {

        Vector4f local = new Vector4f(
                worldPos.x - cameraPos.x,
                worldPos.y - cameraPos.y,
                worldPos.z - cameraPos.z,
                1.0f);

        Vector4f view = new Vector4f();
        viewMatrix.transform(local, view);

        Vector4f clip = new Vector4f();
        projMatrix.transform(view, clip);

        if (clip.w <= 0.0f) return Optional.empty();

        float ndcX = clip.x / clip.w;
        float ndcY = clip.y / clip.w;

        float screenX = (ndcX * 0.5f + 0.5f) * viewportWidth;
        float screenY = (1.0f - (ndcY * 0.5f + 0.5f)) * viewportHeight;

        return Optional.of(new Vector2f(screenX, screenY));
    }

    /**
     * Projects to GUI-scaled coordinates with this frame's world matrices, view bobbing
     * included. Safe during Render2DEvent, where the world model-view stack is already popped.
     *
     * @return (x, y) in GUI units and z = view depth in blocks; empty when behind the camera
     */
    public static Optional<Vector3f> projectToGui(net.minecraft.world.phys.Vec3 worldPos) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.gameRenderer == null) return Optional.empty();
        Matrix4f viewProjection = FrameMatrices.getGuiViewProjection();
        if (viewProjection == null) return Optional.empty();
        // Subtract in double: far from spawn, float world coordinates would jitter.
        net.minecraft.world.phys.Vec3 relative = worldPos.subtract(mc.gameRenderer.mainCamera().position());
        Vector4f clip = viewProjection.transform(new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1f));
        if (clip.w <= 0.0f) return Optional.empty();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        return Optional.of(new Vector3f(
                (clip.x / clip.w * 0.5f + 0.5f) * w,
                (0.5f - clip.y / clip.w * 0.5f) * h,
                clip.w));
    }

    /**
     * GUI units covered by one block at {@code depth}, using this frame's vertical projection scale. 0 before a frame's
     * matrices are captured, when {@link #projectToGui} is empty too.
     */
    public static float guiUnitsPerBlock(float depth) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        // 1.21.11's Camera holds no projection: this is the projection * bobbing * view rotation projectToGui uses.
        Matrix4f projection = FrameMatrices.getGuiViewProjection();
        if (projection == null) return 0f;
        // Column-length of the Y row is rotation-invariant (bobbing and view are rotations): it equals the projection's m11.
        float m11 = (float) Math.sqrt(projection.m01() * projection.m01()
                + projection.m11() * projection.m11() + projection.m21() * projection.m21());
        return m11 * mc.getWindow().getGuiScaledHeight() * 0.5f / depth;
    }

    public static Optional<net.minecraft.world.phys.Vec2> project(net.minecraft.world.phys.Vec3 worldPos) {
        float partialTicks = net.minecraft.client.Minecraft.getInstance()
                .getDeltaTracker().getGameTimeDeltaPartialTick(false);
        return project(worldPos, partialTicks);
    }

    public static Optional<net.minecraft.world.phys.Vec2> project(net.minecraft.world.phys.Vec3 worldPos, float partialTicks) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.gameRenderer == null || mc.getWindow() == null) return Optional.empty();

        Matrix4f proj = FrameMatrices.getProjection();
        if (proj == null) return Optional.empty();

        net.minecraft.world.phys.Vec3 cam = mc.gameRenderer.mainCamera().position();
        Vector3f world = new Vector3f((float) worldPos.x, (float) worldPos.y, (float) worldPos.z);
        Vector3f camera = new Vector3f((float) cam.x, (float) cam.y, (float) cam.z);

        Matrix4f view = com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrixCopy();

        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();

        return project(world, camera, view, proj, w, h)
                .map(v -> new net.minecraft.world.phys.Vec2(v.x, v.y));
    }
}
