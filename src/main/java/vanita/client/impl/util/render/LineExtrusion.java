package vanita.client.impl.util.render;

import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Matrix4f;

public final class LineExtrusion {

    private LineExtrusion() {}

    /**
     * Projects a segment and returns an NDC quad with butt ends and a half-pixel
     * coverage margin across its width. Order: start-left, start-right, end-right, end-left.
     * Clip before dividing by w so segments crossing the camera cannot flip/explode.
     */
    public static Vector3f[] extrudeScreen(Vector3f start, Vector3f end, Matrix4f transform,
                                          int width, int height, float widthPx, boolean zZeroToOne) {
        return extrudeScreen(start, end, transform, width, height, widthPx, zZeroToOne, false);
    }

    public static Vector3f[] extrudeScreen(Vector3f start, Vector3f end, Matrix4f transform,
                                          int width, int height, float widthPx, boolean zZeroToOne, boolean squareCaps) {
        if (width <= 0 || height <= 0 || !Float.isFinite(widthPx)) return new Vector3f[0];
        Vector4f a = transform.transform(new Vector4f(start, 1));
        Vector4f b = transform.transform(new Vector4f(end, 1));
        if (!a.isFinite() || !b.isFinite()
                || !clip(a, b, zZeroToOne ? a.z : a.z + a.w, zZeroToOne ? b.z : b.z + b.w)
                || !clip(a, b, a.w - a.z, b.w - b.z)
                || a.w <= 1e-6f || b.w <= 1e-6f) return new Vector3f[0];
        a.div(a.w);
        b.div(b.w);
        float dx = (b.x - a.x) * width * 0.5f;
        float dy = (b.y - a.y) * height * 0.5f;
        float length = (float) Math.hypot(dx, dy);
        float tx = length > 1e-6f ? dx / length : 1f;
        float ty = length > 1e-6f ? dy / length : 0f;
        float radius = (Math.max(1f, widthPx) + 1f) * 0.5f;
        float alongX = squareCaps ? tx * radius * 2f / width : 0f;
        float alongY = squareCaps ? ty * radius * 2f / height : 0f;
        float sideX = -ty * radius * 2f / width;
        float sideY = tx * radius * 2f / height;
        return new Vector3f[] {
                new Vector3f(a.x - alongX + sideX, a.y - alongY + sideY, a.z),
                new Vector3f(a.x - alongX - sideX, a.y - alongY - sideY, a.z),
                new Vector3f(b.x + alongX - sideX, b.y + alongY - sideY, b.z),
                new Vector3f(b.x + alongX + sideX, b.y + alongY + sideY, b.z)
        };
    }

    private static boolean clip(Vector4f a, Vector4f b, float da, float db) {
        if (da < 0 && db < 0) return false;
        if (da < 0) a.lerp(b, da / (da - db));
        else if (db < 0) b.lerp(a, db / (db - da));
        return true;
    }

    /** 4 vertices, order: [p1-left, p1-right, p2-right, p2-left]. widthPx is total width in pixels. */
    public static Vector2f[] extrude2D(float x1, float y1, float x2, float y2, float widthPx) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-6f) {
            // Degenerate: return a zero-area quad centered on p1.
            return new Vector2f[] {
                    new Vector2f(x1, y1), new Vector2f(x1, y1),
                    new Vector2f(x2, y2), new Vector2f(x2, y2)
            };
        }
        float nx = dy / len;   // perpendicular = (dy, -dx) normalized
        float ny = -dx / len;
        float half = widthPx * 0.5f;
        return new Vector2f[] {
                new Vector2f(x1 - nx * half, y1 - ny * half),
                new Vector2f(x1 + nx * half, y1 + ny * half),
                new Vector2f(x2 + nx * half, y2 + ny * half),
                new Vector2f(x2 - nx * half, y2 - ny * half)
        };
    }

    /** 4 vertices, order: [p1-left, p1-right, p2-right, p2-left]. wWorld1/wWorld2 are total widths in world units at each end. */
    public static Vector3f[] extrude3D(Vector3f p1, Vector3f p2, Vector3f viewDir, float wWorld1, float wWorld2) {
        Vector3f dir = new Vector3f(p2).sub(p1);
        float len = dir.length();
        if (len < 1e-6f) {
            return new Vector3f[] {
                    new Vector3f(p1), new Vector3f(p1),
                    new Vector3f(p2), new Vector3f(p2)
            };
        }
        dir.div(len);
        Vector3f perp = new Vector3f(dir).cross(viewDir);
        float pLen = perp.length();
        if (pLen < 1e-6f) {
            // Line is parallel to the view direction; pick an arbitrary orthogonal.
            perp = new Vector3f(1, 0, 0).cross(dir);
            if (perp.length() < 1e-6f) perp = new Vector3f(0, 1, 0).cross(dir);
            perp.normalize();
        } else {
            perp.div(pLen);
        }
        float h1 = wWorld1 * 0.5f;
        float h2 = wWorld2 * 0.5f;
        return new Vector3f[] {
                new Vector3f(p1).sub(perp.x * h1, perp.y * h1, perp.z * h1),
                new Vector3f(p1).add(perp.x * h1, perp.y * h1, perp.z * h1),
                new Vector3f(p2).add(perp.x * h2, perp.y * h2, perp.z * h2),
                new Vector3f(p2).sub(perp.x * h2, perp.y * h2, perp.z * h2)
        };
    }
}
