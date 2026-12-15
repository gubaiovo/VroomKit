package VroomKit.client;

import VroomKit.motion.Tires;
import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import org.joml.Vector3f;

/** Block units, centre at the model origin. The nose points along positive X. */
final class CarMesh extends ToyMesh {
    static final float RADIUS = Tires.RADIUS;
    private static final int INK = 0xFF203043, TYRE = 0xFF172030, HUB = 0xFFE8ECE6;
    private static final int GLASS = 0xFF356179;
    private static final float STUD = .034f, PLATE = .023f, DECK = -.013f;

    private enum Detail { STANDARD, WORKSHOP, HOVER, FOCUS }

    // Only the workshop needs the mapping from rendered faces back to editable pieces.
    private int firstPiece;
    private int[] ends;

    int pieceAt(int face) {
        if (ends == null || face < firstPiece) return -1;
        for (int i = 0; i < ends.length; i++) {
            if (ends[i] > face) return i;
        }
        return -1;
    }

    static CarMesh body(Shell shell, String paint) {
        return body(shell, paint, Shell.LAYERS - 1, false);
    }

    static CarMesh body(Shell shell, String paint, int through, boolean workshop) {
        var mesh = new CarMesh();
        int color = switch (paint) {
            case "mint" -> 0xFF64DFC1;
            case "cobalt" -> 0xFF3861D7;
            case "ivory" -> 0xFFFFE6BF;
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
        if (workshop) {
            mesh.firstPiece = mesh.mark();
            mesh.ends = new int[shell.pieces().size()];
        }
        var conflicts = shell.conflicts();
        for (int i = 0; i < shell.pieces().size(); i++) {
            var piece = shell.pieces().get(i);
            if (piece.y() > through) continue;
            int tint = switch (paint) {
                case "mint" -> piece.y() >= 3 ? 0xFFFFEEC3 : color;
                case "cobalt" -> piece.y() >= 3 || piece.z() >= 12 ? 0xFF52D8F8 : color;
                case "ivory" -> piece.y() >= 3 ? 0xFFD5836C : color;
                default -> color;
            };
            mesh.add(piece, tint, conflicts.containsKey(i) ? 0xFFFF374C : 0,
                    workshop ? Detail.WORKSHOP : Detail.STANDARD);
            if (workshop) mesh.ends[i] = mesh.mark();
        }
        return mesh;
    }

    static CarMesh highlight(Piece piece, boolean removing) {
        var mesh = new CarMesh();
        mesh.add(piece, 0, removing ? 0xEDFF5A71 : 0xD064F1CF, Detail.FOCUS);
        return mesh;
    }

    static CarMesh preview(Piece piece, boolean allowed) {
        var mesh = new CarMesh();
        mesh.add(piece, 0, allowed ? 0xCC4FFFD6 : 0xDFFF4561, Detail.HOVER);
        return mesh;
    }

    private void add(Piece p, int paint, int tint, Detail detail) {
        boolean preview = detail == Detail.HOVER || detail == Detail.FOCUS;
        float rim = detail == Detail.WORKSHOP ? .0022f : 0;
        float x = (7 - p.z() - p.length() * .5f) * STUD;
        float z = (p.x() - 4 + p.width() * .5f) * STUD;
        // Give the preview its own surface, even when it overlaps an installed part.
        float y = DECK + p.y() * PLATE + (preview ? .001f : 0);
        float inset = preview ? -.0003f : .0007f;
        float l = p.part().length * STUD * .5f - inset;
        float w = p.part().width * STUD * .5f - inset;
        float h = p.part().height * PLATE;
        int first = mark();
        switch (p.part()) {
            case BRICK -> {
                prism(-l, 0, -w, l, h - .003f, w, h - .003f, paint, rim);
                for (float dx : new float[]{-.017f, .017f}) {
                    for (float dz : new float[]{-.017f, .017f}) {
                        prism(dx - .009f, h - .003f, dz - .009f, dx + .009f, h, dz + .009f, h, paint, rim * .65f);
                    }
                }
            }
            case TILE -> prism(-l, 0, -w, l, h, w, h, paint, rim);
            case SLOPE -> {
                prism(-l, 0, -w, l, h, w, .004f, paint, rim);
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
        move(first, angle, x, y, z, tint);
        if (detail == Detail.HOVER && p.part() == Part.SLOPE) {
            // Use the same downhill direction as the arrow in the stud plan.
            int arrow = mark();
            for (int side : new int[]{-1, 1}) {
                var a = onSlope(-.012f, .014f * side, l, h);
                var b = onSlope(-.002f, .014f * side, l, h);
                var c = onSlope(.016f, 0, l, h);
                var d = onSlope(.006f, 0, l, h);
                if (side > 0) face(a, b, c, d, 0xF0FFFFFF);
                else face(d, c, b, a, 0xF0FFFFFF);
            }
            move(arrow, angle, x, y, z, 0);
        }
    }

    private static Vector3f onSlope(float x, float z, float l, float h) {
        return new Vector3f(x, h + (.004f - h) * (x + l) / (2 * l) + .0006f, z);
    }

    private void wedge(float x0, float x1, float w, float a, float b, int c) {
        prism(x0, 0, -w, x1, a, w, b, c);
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

}
