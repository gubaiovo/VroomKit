package VroomKit.client;

import VroomKit.challenge.SiteAim;
import VroomKit.challenge.SiteParts;
import VroomKit.challenge.Track;
import VroomKit.challenge.Track.Part;
import java.util.List;
import net.minecraft.world.phys.AABB;

/** Opaque pieces are paid. Cyan glass is the remaining blueprint. The selector is a separate mesh. */
final class PlanMesh {
    private PlanMesh() {}

    static ToyMesh draw(Track track, SiteParts installed, SiteAim filter) {
        var mesh = new CourseMesh(track, 0, false, List.of(), i -> installed.has(i) && filter.includes(track, i));
        for (int i = 0; i < track.size(); i++) {
            if (installed.has(i) || !filter.includes(track, i)) continue;
            var box = SiteAim.bounds(track, i);
            var part = track.part(i);
            int tint = part == Part.LAUNCH ? 0x9EFFB546 : part == Part.TRAY ? 0x9E9AE358
                    : part.scenery() ? 0x3663C9EC : 0x6037DED5;
            float x = (float) box.minX, z = (float) box.minZ, y = (float) box.minY;
            float u = (float) box.maxX, v = (float) box.maxZ, h = (float) box.maxY;
            if (part == Part.SLOPE) {
                var t = track.tiles().get(i);
                var from = track.tiles().get(i - 1);
                int start = mesh.mark();
                mesh.prism(-.48f, y, -.48f, .48f, .1f + .5f * t.fromHalf(), .48f,
                        .1f + .5f * t.toHalf(), tint);
                mesh.move(start, (float) -Math.atan2(t.dz(from), t.dx(from)), x + .5f, 0, z + .5f, 0);
            } else mesh.box(x + .025f, y + .01f, z + .025f, u - .025f, h - .01f, v - .025f, tint);
            border(mesh, box.deflate(.022), .014f, part.scenery() ? 0x785EBBEB : 0xC06CEFD4, false);
        }
        return mesh;
    }

    static ToyMesh selection(Track track, int slot, boolean paid) {
        var mesh = new ToyMesh();
        var box = SiteAim.bounds(track, slot).inflate(.012);
        border(mesh, box, .032f, paid ? 0xFFFFC44D : 0xFF89FFF1, true);
        return mesh;
    }

    private static void border(ToyMesh mesh, AABB b, float w, int color, boolean full) {
        float x = (float) b.minX, y = (float) b.minY, z = (float) b.minZ;
        float u = (float) b.maxX, h = (float) b.maxY, v = (float) b.maxZ;
        for (float top : full ? new float[]{y, h - w} : new float[]{h - w}) {
            for (float side : new float[]{x, u - w}) mesh.box(side, top, z, side + w, top + w, v, color);
            for (float side : new float[]{z, v - w}) mesh.box(x, top, side, u, top + w, side + w, color);
        }
        if (full || b.getYsize() > .4) {
            for (float left : new float[]{x, u - w}) for (float front : new float[]{z, v - w}) {
                mesh.box(left, y, front, left + w, h, front + w, color);
            }
        }
    }
}
