package VroomKit.client;

import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import org.joml.Vector3f;

/** Block units, centre at the model origin. The nose points along positive X. */
final class CarMesh extends ToyMesh {
    static final float RADIUS = Tires.RADIUS;
    private static final int INK = 0xFF203043, TYRE = 0xFF172030, HUB = 0xFFE8ECE6;
    private static final int GLASS = 0xFF356179, GINGER = 0xFFFB8436, MAIL = 0xFF16847C;
    private static final float STUD = .034f, PLATE = .023f, DECK = -.013f;

    final Tuning.Board board;
    final Tuning.Spring suspension;

    private CarMesh() { this(Tuning.Board.SHORT, Tuning.Spring.LOW); }
    private CarMesh(Tuning.Board board, Tuning.Spring suspension) {
        this.board = board;
        this.suspension = suspension;
    }
    float wheelX(int axle) { return (float) (axle * board.wheelbase / 2); }
    float wheelY() { return -.125f + RADIUS - (float) suspension.lift / 2; }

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
        return body(shell, paint, through, workshop, Tuning.Spring.LOW);
    }

    static CarMesh body(Shell shell, String paint, int through, boolean workshop, Tuning.Spring spring) {
        var mesh = new CarMesh(shell.board(), spring);
        int color = switch (paint) {
            case "mint" -> 0xFF64DFC1;
            case "honey" -> 0xFFFFC627;
            case "tangerine" -> GINGER;
            case "cobalt" -> 0xFF3861D7;
            case "ivory" -> 0xFFFFE6BF;
            case "cyan" -> 0xFF5CC9F1;
            case "red" -> 0xFFEB514D;
            default -> 0xFFFFBD36;
        };
        float end = (float) shell.board().length / 2;
        float waist = end - .165f;
        mesh.box(-end + .009f, -.089f, -.091f, end - .009f, -.041f, .091f, INK);
        mesh.box(-end + .001f, -.052f, -.10f, end - .001f, -.014f, .10f, color);
        mesh.box(-end + .008f, -.023f, -.105f, end - .008f, DECK, .105f, color);
        mesh.box(-end + .002f, -.045f, -.045f, -end + .007f, -.027f, .045f, INK);
        mesh.box(-end, -.043f, -.024f, -end + .003f, -.029f, .024f, HUB);
        mesh.box(-waist, -.075f, -.121f, waist, -.050f, .121f, INK);
        mesh.box(-waist, -.050f, -.124f, waist, DECK, .124f, color);
        mesh.box(.006f - waist, -.047f, -.126f, waist - .006f, -.039f, .126f, HUB);
        for (int axle : new int[]{-1, 1}) {
            float x = mesh.wheelX(axle);
            mesh.box(x - .067f, DECK, -.136f, x + .067f, .009f, -.068f, color);
            mesh.box(x - .067f, DECK, .068f, x + .067f, .009f, .136f, color);
            mesh.box(x - .068f, -.039f, -.10f, x + .068f, DECK, .10f, INK);
            mesh.box(x - .064f, DECK, .099f, x + .064f, -.009f, .141f, INK);
            mesh.box(x - .064f, DECK, -.141f, x + .064f, -.009f, -.099f, INK);
            if (spring == Tuning.Spring.HIGH) {
                mesh.box(x - .014f, -.114f, -.111f, x + .014f, -.098f, .111f, INK);
                for (float z : new float[]{-.09f, .09f}) {
                    mesh.box(x - .011f, -.103f, z - .01f, x + .011f, -.068f, z + .01f, HUB);
                    for (int i = 0; i < 3; i++) {
                        float y = -.098f + i * .010f;
                        mesh.box(x - .015f, y, z - .014f, x + .015f, y + .005f, z + .014f, 0xFFF47730);
                    }
                }
            }
        }
        mesh.box(-end, -.071f, -.114f, .031f - end, -.048f, .114f, INK);
        mesh.box(end - .031f, -.071f, -.114f, end, -.048f, .114f, INK);
        mesh.box(end - .004f, -.046f, -.051f, end, -.028f, .051f, INK);
        for (int side : new int[]{-1, 1}) {
            float z = side * .077f;
            mesh.box(-end, -.044f, z - .019f, .01f - end, -.021f, z + .019f, 0xFFFF4343);
            mesh.box(end - .004f, -.044f, z - .019f, end, -.021f, z + .019f, GLOW);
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
                case "honey" -> (piece.y() == 0 && (piece.z() == 5 || piece.z() == 9 || piece.z() == 13)
                        || piece.y() == 3 && piece.z() == 8) ? 0xFF493039 : color;
                case "tangerine" -> piece.z() == 10 && piece.y() >= 2 ? MAIL
                        : piece.part() == Part.TILE || piece.z() == 6 && piece.y() == 0 ? 0xFFFFE4AF : color;
                case "cobalt" -> piece.y() >= 3 || piece.z() >= 12 ? 0xFF52D8F8 : color;
                case "ivory" -> piece.y() >= 3 ? 0xFFD5836C : color;
                default -> color;
            };
            mesh.add(piece, tint, conflicts.containsKey(i) ? 0xFFFF374C : 0,
                    workshop ? Detail.WORKSHOP : Detail.STANDARD);
            if (workshop) mesh.ends[i] = mesh.mark();
        }
        if (spring == Tuning.Spring.HIGH) mesh.move(0, 0, 0, (float) spring.lift / 2, 0, 0);
        return mesh;
    }

    static CarMesh highlight(Piece piece, boolean removing, Tuning tuning) {
        var mesh = new CarMesh(tuning.board(), tuning.spring());
        mesh.add(piece, 0, removing ? 0xEDFF5A71 : 0xD064F1CF, Detail.FOCUS);
        return mesh;
    }

    static CarMesh preview(Piece piece, boolean allowed, Tuning tuning) {
        var mesh = new CarMesh(tuning.board(), tuning.spring());
        mesh.add(piece, 0, allowed ? 0xCC4FFFD6 : 0xDFFF4561, Detail.HOVER);
        return mesh;
    }

    private void add(Piece p, int paint, int tint, Detail detail) {
        boolean preview = detail == Detail.HOVER || detail == Detail.FOCUS;
        float rim = detail == Detail.WORKSHOP ? .0022f : 0;
        float x = (board.studs / 2f - p.z() - p.length() * .5f) * STUD;
        float z = (p.x() - 4 + p.width() * .5f) * STUD;
        // Give the preview its own surface, even when it overlaps an installed part.
        float y = DECK + p.y() * PLATE + (preview ? .001f + (float) suspension.lift / 2 : 0);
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
                if (paint == GINGER) whiskers(l, h);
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
                if (paint == MAIL) {
                    for (int side : new int[]{-1, 1}) {
                        int flap = mark();
                        box(-.017f, .002f, -.002f, .017f, .003f, .002f, INK);
                        move(flap, side * -1.04f, .004f, 0, side * .015f, 0);
                    }
                    box(-.009f, .003f, -.005f, .001f, .004f, .005f, 0xFFE9494A);
                } else box(-l, .002f, -w * .52f, l, .003f, w * .52f, 0xFFE9494A);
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

    // The print belongs to the hood, including for picking and disassembly.
    private void whiskers(float l, float h) {
        for (int side : new int[]{-1, 1}) {
            float eye = side * .028f, cheek = side * .045f;
            box(.31f * l, .66f * h, eye - .006f, .62f * l, .952f * h, eye + .006f, INK);
            box(.41f * l, .952f * h, eye, .5f * l, .97f * h, eye + .004f, HUB);
            for (float j : new float[]{.66f, .83f}) {
                box((j - .1f) * l, .42f * h, cheek - .016f, (j + .02f) * l,
                        (1.52f - j) * h, cheek + .016f, 0xFF8D4021);
            }
        }
        box(.66f * l, .38f * h, -.009f, .9f * l, .73f * h, .009f, 0xFFAD3543);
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
