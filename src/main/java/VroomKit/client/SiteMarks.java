package VroomKit.client;

import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.CourseBook.Problem;
import VroomKit.challenge.Footprint;
import VroomKit.challenge.Track;
import net.minecraft.core.BlockPos;

/** The same heading, conflict and standing marks for surveys and saved works. */
final class SiteMarks {
    private static final int MINT = 0xFF59FFD8, GOLD = 0xFFFFC436, RED = 0xFFFF584C;

    private SiteMarks() {}

    static void draw(ToyMesh mesh, Track track, Footprint bounds, int height, BlockPos origin, Check check) {
        int color = check.clear() ? MINT : RED;
        float w = bounds.west(), n = bounds.north(), e = bounds.east() + 1, s = bounds.south() + 1;
        for (float y : new float[]{.012f, height - .024f}) {
            for (float x : new float[]{w, e - .024f}) mesh.box(x, y, n, x + .024f, y + .024f, s, color);
            for (float z : new float[]{n, s - .024f}) mesh.box(w, y, z, e, y + .024f, z + .024f, color);
        }
        for (float x : new float[]{w, e - .024f}) for (float z : new float[]{n, s - .024f}) {
            mesh.box(x, .03f, z, x + .024f, height - .023f, z + .024f, color);
        }

        var start = track.tiles().getFirst();
        var next = track.tiles().get(1);
        int first = mesh.mark();
        mesh.box(-.38f, .11f, -.08f, .12f, .17f, .08f, GOLD);
        for (int i = 0; i < 5; i++) {
            float x = .08f + .075f * i, h = .32f - .06f * i;
            mesh.box(x, .11f, -h, x + .075f, .17f, h, GOLD);
        }
        mesh.box(-.3f, .14f, -.032f, -.24f, .85f, .032f, GOLD);
        mesh.box(-.24f, .54f, -.03f, .12f, .85f, .03f, GOLD);
        mesh.box(.12f, .62f, -.03f, .24f, .77f, .03f, GOLD);
        mesh.move(first, (float) -Math.atan2(next.dz(start), next.dx(start)), start.x() + .5f, 0, start.z() + .5f, 0);

        if (check.stand() != null) {
            var foot = check.stand().subtract(origin);
            float x = foot.getX(), z = foot.getZ();
            for (float offset : new float[]{.26f, .57f}) {
                mesh.box(x + offset, .018f, z + .22f, x + offset + .17f, .038f, z + .5f, MINT);
                mesh.box(x + offset, .018f, z + .55f, x + offset + .17f, .038f, z + .71f, MINT);
            }
            mesh.box(x + .07f, .009f, z + .08f, x + .93f, .015f, z + .92f, 0x6641EFAD);
        }
        if (!check.clear()) {
            var offset = check.pos().subtract(origin);
            float x = offset.getX(), y = offset.getY(), z = offset.getZ();
            float h = check.problem() == Problem.SELF ? .15f : 1.01f;
            mesh.box(x - .01f, y - .01f, z - .01f, x + 1.01f, y + h, z + 1.01f, 0xA4FF4C47);
        }
    }
}
