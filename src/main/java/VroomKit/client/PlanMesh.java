package VroomKit.client;

import VroomKit.challenge.SiteAim;
import VroomKit.challenge.SiteParts;
import VroomKit.challenge.Track;
import VroomKit.challenge.Track.Part;
import VroomKit.challenge.TrackShape;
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
            if (part == Part.SLOPE) {
                for (int j = 0; j < TrackShape.STEPS; j++) {
                    var step = TrackShape.step(track, i, j);
                    ghost(mesh, step, tint);
                    border(mesh, step.deflate(.01), .012f, 0xC06CEFD4, false);
                }
                continue;
            }
            ghost(mesh, box, tint);
            border(mesh, box.deflate(.022), .014f, part.scenery() ? 0x785EBBEB : 0xC06CEFD4, false);
        }
        return mesh;
    }

    private static void ghost(ToyMesh mesh, AABB box, int tint) {
        mesh.box((float) box.minX + .018f, (float) box.minY + .005f, (float) box.minZ + .018f,
                (float) box.maxX - .018f, (float) box.maxY - .005f, (float) box.maxZ - .018f, tint);
    }

    static ToyMesh selection(Track track, int slot, boolean paid, boolean unavailable) {
        var mesh = new ToyMesh();
        int color = unavailable ? 0xFFFF625C : paid ? 0xFFFFC44D : 0xFF89FFF1;
        if (track.part(slot) == Part.SLOPE) {
            for (int i = 0; i < TrackShape.STEPS; i++) {
                border(mesh, TrackShape.step(track, slot, i).inflate(.008), .021f, color, true);
            }
        } else {
            var box = SiteAim.bounds(track, slot).inflate(.012);
            border(mesh, box, .032f, color, true);
            // Dark backing and a raised mark distinguish the three actions on similarly colored ground.
            var center = box.getCenter().add(-box.getXsize() * .28, 0, -box.getZsize() * .28);
            float y = (float) box.maxY + .009f;
            int first = mesh.mark();
            mesh.box(-.119f, y, -.119f, .119f, y + .012f, .119f, 0xFF102433);
            mesh.box(-.09f, y + .012f, -.02f, .09f, y + .018f, .02f, color);
            if (!paid || unavailable) {
                mesh.box(-.02f, y + .012f, -.09f, .02f, y + .019f, .09f, color);
            }
            mesh.move(first, unavailable ? (float) (Math.PI / 4) : 0, (float) center.x, 0, (float) center.z, 0);
        }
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
