package VroomKit.client;

import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.Track;
import VroomKit.challenge.Track.Layout;
import VroomKit.challenge.Track.Part;
import net.minecraft.core.BlockPos;
import org.joml.Vector3f;

/** Build road modules in the direction of travel. Local +X is forward, +Z is the driver's right. */
final class CourseMesh extends ToyMesh {
    private static final int BASE = 0xFF172D43, ROAD = 0xFF354B61, MINT = 0xFF67E5CC, IVORY = 0xFFFFF5D7;
    private static final int GOLD = 0xFFFFBC45, RED = 0xFFFF5D50, GREEN = 0xFF51FF81;
    private static final float TOP = 1 / 16f;

    CourseMesh(Layout layout, int passed, boolean finished) {
        this(layout.track(), passed, finished, true);
    }

    CourseMesh(Track track, int passed, boolean finished, boolean challenge) {
        var tiles = track.tiles();
        int gate = 0;
        for (int i = 0; i < tiles.size(); i++) {
            var tile = tiles.get(i);
            var next = tiles.get(Math.min(i + 1, tiles.size() - 1));
            var last = tiles.get(Math.max(i - 1, 0));
            int dx = i == 0 ? next.dx(tile) : tile.dx(last);
            int dz = i == 0 ? next.dz(tile) : tile.dz(last);
            int start = mark();
            box(-.494f, 0, -.494f, .494f, .045f, .494f, BASE);
            box(-.49f, .045f, -.49f, .49f, TOP, .49f, tile.part() == Part.TRAY && finished ? 0xFF217964 : ROAD);
            if (tile.part() == Part.CORNER) {
                gate++;
                bend(dx * next.dz(tile) - dz * next.dx(tile), challenge ? gate : 0, challenge ? (gate <= passed ? GREEN : GOLD) : MINT);
            } else {
                int stripe = tile.part() == Part.TRAY ? (finished ? GREEN : GOLD) : MINT;
                for (float z : new float[]{-.44f, .40f}) line(-.48f, z, .48f, z + .04f, stripe);
                switch (tile.part()) {
                    case STRAIGHT -> {
                        line(-.27f, -.024f, -.035f, .024f, IVORY);
                        for (int j = 0; j < 4; j++) {
                            float x = .14f - .042f * j, z = .032f * j;
                            line(x, z, x + .065f, z + .036f, MINT);
                            line(x, -z - .036f, x + .065f, -z, MINT);
                        }
                    }
                    case LAUNCH -> {
                        line(-.46f, -.40f, -.42f, .40f, MINT);
                        checks(.27f);
                    }
                    case TRAY -> {
                        checks(-.46f);
                        line(.41f, -.40f, .46f, .40f, stripe);
                        for (float z : new float[]{-.28f, .235f}) line(-.17f, z, .28f, z + .045f, stripe);
                    }
                    default -> throw new IllegalStateException();
                }
            }
            move(start, (float) -Math.atan2(dz, dx), tile.x() + .5f, 0, tile.z() + .5f, 0);
        }
    }

    void outline(Layout layout, BlockPos origin, Check check) {
        int color = check.clear() ? MINT : RED;
        float w = layout.width(), d = layout.depth(), h = layout.height();
        for (float y : new float[]{.01f, h - .02f}) {
            for (float x : new float[]{0, w - .02f}) box(x, y, 0, x + .02f, y + .02f, d, color);
            for (float z : new float[]{0, d - .02f}) box(0, y, z, w, y + .02f, z + .02f, color);
        }
        for (float x : new float[]{0, w - .02f}) {
            for (float z : new float[]{0, d - .02f}) box(x, .03f, z, x + .02f, h - .02f, z + .02f, color);
        }
        if (!check.clear()) {
            var offset = check.pos().subtract(origin);
            float x = offset.getX(), y = offset.getY(), z = offset.getZ();
            box(x - .01f, y - .01f, z - .01f, x + 1.01f, y + 1.01f, z + 1.01f, 0xA4FF4C47);
        }
    }

    private void line(float x, float z, float u, float v, int color) {
        box(x, TOP, z, u, TOP + .003f, v, color);
    }

    private void checks(float start) {
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 8; j++) {
                float x = start + i * .09f, z = -.36f + j * .09f;
                line(x, z, x + .09f, z + .09f, (i + j) % 2 == 0 ? IVORY : BASE);
            }
        }
    }

    private void bend(int side, int number, int color) {
        for (float r : new float[]{.06f, .90f}) {
            for (int i = 0; i < 12; i++) {
                var a = arc(i, r, side);
                var b = arc(i, r + .04f, side);
                var c = arc(i + 1, r + .04f, side);
                var d = arc(i + 1, r, side);
                if (side < 0) face(a, b, c, d, color);
                else face(a, d, c, b, color);
            }
        }
        line(-.48f, -.38f, -.455f, .38f, color);
        if (number == 0) return;
        float z = -.34f * side;
        box(.32f, TOP, z - .023f, .37f, .48f, z + .023f, BASE);
        box(.31f, .38f, z - .14f, .38f, .71f, z + .14f, color);
        String[] glyph = number == 1 ? new String[]{"010", "110", "010", "010", "111"}
                : new String[]{"111", "001", "111", "100", "111"};
        for (int j = 0; j < glyph.length; j++) {
            for (int i = 0; i < 3; i++) {
                if (glyph[j].charAt(i) == '0') continue;
                float y = .62f - j * .05f, u = z + (i - 1.5f) * .05f;
                box(.303f, y, u, .31f, y + .05f, u + .05f, BASE);
                box(.38f, y, 2 * z - u - .05f, .387f, y + .05f, 2 * z - u, BASE);
            }
        }
    }

    private Vector3f arc(int step, float radius, int side) {
        double angle = step * Math.PI / 24;
        return new Vector3f(-.5f + radius * (float) Math.sin(angle), TOP + .003f,
                side * (.5f - radius * (float) Math.cos(angle)));
    }
}
