package VroomKit.client;

import VroomKit.motion.Tires;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Block units, centre at the model origin. The nose points along positive X. */
final class CarMesh {
    static final float RADIUS = Tires.RADIUS;
    private static final int INK = 0xFF203043, TYRE = 0xFF172030, HUB = 0xFFE8ECE6;
    private static final int GLASS = 0xFF356179, GLOW = 0xFFFFF4B0;
    private static final float STUD = .034f, PLATE = .023f, DECK = -.013f;
    private final List<Face> faces = new ArrayList<>();
    private record Face(Vector3fc a, Vector3fc b, Vector3fc c, Vector3fc d, Vector3fc normal, int color) {}

    static CarMesh body(Shell shell, String paint) {
        var mesh = new CarMesh();
        int color = switch (paint) {
            case "cyan" -> 0xFF5CC9F1;
            case "red" -> 0xFFEB514D;
            default -> 0xFFFFBD36;
        };
        mesh.box(-.241f, -.089f, -.091f, .241f, -.041f, .091f, INK);
        mesh.box(-.249f, -.052f, -.10f, .249f, -.014f, .10f, color);
        mesh.box(-.242f, -.023f, -.105f, .242f, DECK, .105f, color);
        mesh.box(-.248f, -.045f, -.045f, -.243f, -.027f, .045f, INK);
        mesh.box(-.25f, -.043f, -.024f, -.247f, -.029f, .024f, HUB);
        mesh.box(-.085f, -.075f, -.121f, .085f, -.050f, .121f, INK);
        mesh.box(-.085f, -.050f, -.124f, .085f, DECK, .124f, color);
        mesh.box(-.079f, -.047f, -.126f, .079f, -.039f, .126f, HUB);
        for (int axle : new int[]{-1, 1}) {
            float x = axle * .136f;
            mesh.box(x - .067f, DECK, -.136f, x + .067f, .009f, -.068f, color);
            mesh.box(x - .067f, DECK, .068f, x + .067f, .009f, .136f, color);
            mesh.box(x - .068f, -.039f, -.10f, x + .068f, DECK, .10f, INK);
            mesh.box(x - .064f, DECK, .099f, x + .064f, -.009f, .141f, INK);
            mesh.box(x - .064f, DECK, -.141f, x + .064f, -.009f, -.099f, INK);
        }
        mesh.box(-.25f, -.071f, -.114f, -.219f, -.048f, .114f, INK);
        mesh.box(.219f, -.071f, -.114f, .25f, -.048f, .114f, INK);
        mesh.box(.246f, -.046f, -.051f, .25f, -.028f, .051f, INK);
        for (int side : new int[]{-1, 1}) {
            float z = side * .077f;
            mesh.box(-.25f, -.044f, z - .019f, -.24f, -.021f, z + .019f, 0xFFFF4343);
            mesh.box(.246f, -.044f, z - .019f, .25f, -.021f, z + .019f, GLOW);
        }
        var conflicts = shell.conflicts();
        for (int i = 0; i < shell.pieces().size(); i++) {
            mesh.add(shell.pieces().get(i), color, conflicts.containsKey(i));
        }
        return mesh;
    }

    private void add(Piece p, int paint, boolean invalid) {
        float x = (7 - p.z() - p.length() * .5f) * STUD;
        float z = (p.x() - 4 + p.width() * .5f) * STUD;
        float y = DECK + p.y() * PLATE;
        float l = p.part().length * STUD * .5f - .0007f;
        float w = p.part().width * STUD * .5f - .0007f;
        float h = p.part().height * PLATE;
        int first = faces.size();
        switch (p.part()) {
            case BRICK -> {
                box(-l, 0, -w, l, h - .003f, w, paint);
                for (float dx : new float[]{-.017f, .017f}) {
                    for (float dz : new float[]{-.017f, .017f}) {
                        box(dx - .009f, h - .003f, dz - .009f, dx + .009f, h, dz + .009f, paint);
                    }
                }
            }
            case TILE -> box(-l, 0, -w, l, h, w, paint);
            case SLOPE -> {
                wedge(-l, l, w, h, .004f, paint);
                box(-l - .0003f, .006f, -w * .60f, -l, h * .74f, w * .60f, HUB);
            }
            case CURVE_SHELL -> {
                float[] heights = {.5f, .87f, 1, .95f, .77f, .32f};
                for (int i = 0; i < 5; i++) {
                    wedge(-l + l * .4f * i, -l + l * .4f * (i + 1), w, h * heights[i], h * heights[i + 1], paint);
                }
            }
            case WINDOW -> {
                box(-l, 0, -w, l, h, -w + .007f, INK);
                box(-l, 0, w - .007f, l, h, w, INK);
                box(-l, 0, -w + .007f, l, h, w - .007f, 0x994CB9DC);
                box(-l - .0004f, h * .64f, -w * .65f, l + .0004f, h * .83f, -.003f, 0xFF9DDEEA);
            }
            case LIGHT -> {
                box(-l, 0, -w, l, .006f, w, INK);
                box(-l, .006f, -w, l, h, w, GLOW);
            }
            case STICKER -> {
                box(-l, 0, -w, l, .002f, w, HUB);
                box(-l, .002f, -w * .52f, l, .003f, w * .52f, 0xFFE9494A);
            }
        }
        float angle = (float) (-Math.PI / 2 * p.turn());
        for (int i = first; i < faces.size(); i++) {
            var f = faces.get(i);
            faces.set(i, new Face(transform(f.a, angle, x, y, z), transform(f.b, angle, x, y, z),
                    transform(f.c, angle, x, y, z), transform(f.d, angle, x, y, z),
                    new Vector3f(f.normal).rotateY(angle), invalid ? 0xFFFF374C : f.color));
        }
    }

    private static Vector3f transform(Vector3fc v, float radians, float x, float y, float z) {
        return new Vector3f(v).rotateY(radians).add(x, y, z);
    }

    private void wedge(float x0, float x1, float w, float a, float b, int c) {
        prism(x0, 0, -w, x1, a, w, b, c);
    }

    private void box(float x0, float y0, float z0, float x1, float y1, float z1, int c) {
        prism(x0, y0, z0, x1, y1, z1, y1, c);
    }

    private void prism(float x0, float y0, float z0, float x1, float y1, float z1, float top, int color) {
        var a = new Vector3f(x0, y0, z0);
        var b = new Vector3f(x1, y0, z0);
        var c = new Vector3f(x1, y0, z1);
        var d = new Vector3f(x0, y0, z1);
        var e = new Vector3f(x0, y1, z0);
        var f = new Vector3f(x1, top, z0);
        var g = new Vector3f(x1, top, z1);
        var h = new Vector3f(x0, y1, z1);
        face(a, b, c, d, color);
        face(e, h, g, f, color);
        face(a, e, f, b, color);
        face(d, c, g, h, color);
        face(a, d, h, e, color);
        face(b, f, g, c, color);
    }

    static CarMesh window() {
        var glass = new CarMesh();
        glass.box(-.435f, .158f, -.35f, .435f, .626f, .35f, 0x1545BAE1);
        for (float x : new float[]{-.30f, -.25f}) {
            glass.face(new Vector3f(x, .627f, -.225f), new Vector3f(x + .08f, .627f, -.043f),
                    new Vector3f(x + .098f, .627f, -.043f), new Vector3f(x + .018f, .627f, -.225f), 0x87D6F8FF);
        }
        return glass;
    }

    static CarMesh wheel(boolean tread) {
        var mesh = new CarMesh();
        for (int i = 0; i < 12; i++) {
            var a = rim(i, RADIUS, -.024f);
            var b = rim(i, RADIUS, .024f);
            var c = rim(i + 1, RADIUS, .024f);
            var d = rim(i + 1, RADIUS, -.024f);
            if (tread) {
                // Recess every other segment. The outside of each lug stays on the original radius.
                var left = rim(i, RADIUS, 0);
                var right = rim(i + 1, RADIUS, 0);
                mesh.strip(a, d, right, left, i % 2 == 0);
                mesh.strip(left, right, c, b, i % 2 != 0);
            } else mesh.face(a, d, c, b, i % 2 == 0 ? TYRE : INK);
            for (int side : new int[]{-1, 1}) {
                float z = .024f * side;
                int next = i + side;
                mesh.face(rim(i, RADIUS, z), rim(next, RADIUS, z), rim(next, .034f, z), rim(i, .034f, z), TYRE);
                mesh.face(rim(i, .034f, z), rim(next, .034f, z), rim(next, .012f, z), rim(i, .012f, z),
                        i % 3 == 0 ? GLASS : tread ? 0xFFFF9936 : HUB);
            }
        }
        mesh.box(-.012f, -.012f, -.026f, .012f, .012f, .026f, 0xFFFFAE28);
        return mesh;
    }

    private void strip(Vector3f a, Vector3f b, Vector3f c, Vector3f d, boolean recessed) {
        if (!recessed) {
            face(a, b, c, d, INK);
            return;
        }
        var e = new Vector3f(a).mul(.91f, .91f, 1);
        var f = new Vector3f(b).mul(.91f, .91f, 1);
        var g = new Vector3f(c).mul(.91f, .91f, 1);
        var h = new Vector3f(d).mul(.91f, .91f, 1);
        face(e, f, g, h, TYRE);
        face(a, e, h, d, TYRE);
        face(b, c, g, f, TYRE);
        face(a, b, f, e, TYRE);
        face(d, h, g, c, TYRE);
    }

    private static Vector3f rim(int segment, float radius, float z) {
        double angle = segment * Math.PI / 6;
        return new Vector3f((float) Math.cos(angle) * radius, (float) Math.sin(angle) * radius, z);
    }

    private void face(Vector3fc a, Vector3fc b, Vector3fc c, Vector3fc d, int color) {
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
