package VroomKit.challenge;

import VroomKit.challenge.Track.Part;
import VroomKit.challenge.Track.Prop;
import VroomKit.challenge.Track.Tile;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** World collision shared by loans and locally constructed roads. No vanilla block is replaced. */
public final class TrackShape {
    public static final int STEPS = 8;
    public static final double THICKNESS = 1.0 / 16;

    private TrackShape() {}

    /** Consecutive treads differ by exactly one sixteenth, including the join at the downhill end. */
    public static double tread(Tile tile, int step) {
        int rise = tile.toHalf() > tile.fromHalf() ? step + 1 : STEPS - step;
        return tile.low() + rise * THICKNESS;
    }

    /** Relative to the drawing origin, shared by collision, crosshair targeting and outlines. */
    public static AABB step(Track road, int index, int step) {
        var tile = road.tiles().get(index);
        var last = road.tiles().get(index - 1);
        int dx = tile.dx(last), dz = tile.dz(last);
        double halfX = dx == 0 ? .5 : .5 / STEPS, halfZ = dz == 0 ? .5 : .5 / STEPS;
        double dist = (step + .5) / STEPS - .5;
        double x = tile.x() + .5 + dx * dist, z = tile.z() + .5 + dz * dist;
        double base = tread(tile, step);
        return new AABB(x - halfX, base, z - halfZ, x + halfX, base + THICKNESS, z + halfZ);
    }

    public static List<AABB> boxes(BlockPos origin, Track road) {
        return boxes(origin, road, null);
    }

    public static List<AABB> boxes(BlockPos origin, Track road, SiteParts fitted) {
        var result = new ArrayList<AABB>();
        for (int index = 0; index < road.tiles().size(); index++) {
            if (fitted != null && !fitted.has(index)) continue;
            var t = road.tiles().get(index);
            if (t.part() == Part.SLOPE) {
                for (int i = 0; i < STEPS; i++) result.add(step(road, index, i).move(origin));
            } else {
                result.add(new AABB(0, t.low(), 0, 1, t.low() + THICKNESS, 1).move(origin.offset(t.x(), 0, t.z())));
            }
        }
        for (int i = 0; i < road.props().size(); i++) {
            if (fitted == null || fitted.has(i + road.tiles().size())) result.add(prop(road.props().get(i)).move(origin));
        }
        return List.copyOf(result);
    }

    public static AABB prop(Prop prop) {
        double inset = switch (prop.part()) {
            case LAMP -> 5.0 / 16;
            case PLANTER -> .0625;
            default -> 0;
        };
        return new AABB(prop.x() + inset, prop.y(), prop.z() + inset,
                prop.x() + 1 - inset, prop.y() + prop.part().height, prop.z() + 1 - inset);
    }
}
