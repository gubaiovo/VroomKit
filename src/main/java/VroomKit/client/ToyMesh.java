package VroomKit.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import org.joml.Intersectionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Small coloured toy parts. Build during extraction, then submit the completed mesh read-only. */
class ToyMesh {
    static final int GLOW = 0xFFFFF4B0;
    private final List<Face> faces = new ArrayList<>();
    private record Face(Vector3fc a, Vector3fc b, Vector3fc c, Vector3fc d, Vector3fc normal, int color) {}

    final int mark() { return faces.size(); }

    record Hit(int face, float distance) {}

    /** Use the same two triangles as the renderer, including the bevels and sloped surfaces. */
    final Hit cast(Vector3fc origin, Vector3fc direction) {
        int index = -1;
        float nearest = Float.POSITIVE_INFINITY;
        for (int i = 0; i < faces.size(); i++) {
            var f = faces.get(i);
            float t = Intersectionf.intersectRayTriangle(origin, direction, f.a, f.b, f.c, 1e-10f);
            if (t < 0) t = Intersectionf.intersectRayTriangle(origin, direction, f.a, f.c, f.d, 1e-10f);
            if (t >= 0 && t < nearest) {
                index = i;
                nearest = t;
            }
        }
        return new Hit(index, nearest);
    }

    final void move(int first, float angle, float x, float y, float z, int tint) {
        for (int i = first; i < faces.size(); i++) {
            var f = faces.get(i);
            faces.set(i, new Face(transform(f.a, angle, x, y, z), transform(f.b, angle, x, y, z),
                    transform(f.c, angle, x, y, z), transform(f.d, angle, x, y, z),
                    new Vector3f(f.normal).rotateY(angle), tint == 0 ? f.color : tint));
        }
    }

    private static Vector3f transform(Vector3fc v, float radians, float x, float y, float z) {
        return new Vector3f(v).rotateY(radians).add(x, y, z);
    }

    final void box(float x0, float y0, float z0, float x1, float y1, float z1, int c) {
        prism(x0, y0, z0, x1, y1, z1, y1, c);
    }

    final void prism(float x0, float y0, float z0, float x1, float y1, float z1, float top, int color) {
        prism(x0, y0, z0, x1, y1, z1, top, color, 0);
    }

    final void prism(float x0, float y0, float z0, float x1, float y1, float z1, float top, int color, float rim) {
        var a = new Vector3f(x0, y0, z0);
        var b = new Vector3f(x1, y0, z0);
        var c = new Vector3f(x1, y0, z1);
        var d = new Vector3f(x0, y0, z1);
        var e = new Vector3f(x0, y1 - rim, z0);
        var f = new Vector3f(x1, top - rim, z0);
        var g = new Vector3f(x1, top - rim, z1);
        var h = new Vector3f(x0, y1 - rim, z1);
        face(a, b, c, d, color);
        if (rim > 0) {
            // A narrow bevel makes adjacent plates legible in the large workshop preview.
            var i = new Vector3f(x0 + rim, y1, z0 + rim);
            var j = new Vector3f(x1 - rim, top, z0 + rim);
            var k = new Vector3f(x1 - rim, top, z1 - rim);
            var l = new Vector3f(x0 + rim, y1, z1 - rim);
            face(i, l, k, j, color);
            face(e, h, l, i, color);
            face(h, g, k, l, color);
            face(g, f, j, k, color);
            face(f, e, i, j, color);
        } else face(e, h, g, f, color);
        face(a, e, f, b, color);
        face(d, c, g, h, color);
        face(a, d, h, e, color);
        face(b, f, g, c, color);
    }

    final void face(Vector3fc a, Vector3fc b, Vector3fc c, Vector3fc d, int color) {
        var normal = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
        faces.add(new Face(a, b, c, d, normal, color));
    }

    void draw(PoseStack.Pose pose, VertexConsumer vertices, int light, int overlay, boolean glass) {
        for (var face : faces) {
            if ((face.color >>> 24 < 255) != glass) continue;
            vertex(pose, vertices, face, face.a, 0, 0, light, overlay);
            vertex(pose, vertices, face, face.b, 1, 0, light, overlay);
            vertex(pose, vertices, face, face.c, 1, 1, light, overlay);
            vertex(pose, vertices, face, face.d, 0, 1, light, overlay);
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, Face face, Vector3fc point,
                               float u, float v, int light, int overlay) {
        vertices.addVertex(pose, point).setColor(face.color).setUv(u, v).setOverlay(overlay)
                .setLight(face.color == GLOW ? 0xF000F0 : light).setNormal(pose, face.normal);
    }
}
