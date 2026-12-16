package VroomKit.challenge;

import java.util.IntSummaryStatistics;
import net.minecraft.core.BlockPos;

/** Inclusive X/Z limits relative to the course corner or a work's launch plate. */
public record Footprint(int west, int north, int east, int south) {
    public enum Edge {
        NORTH(0, -1), EAST(1, 0), SOUTH(0, 1), WEST(-1, 0),
        NORTH_WEST(-1, -1), NORTH_EAST(1, -1), SOUTH_EAST(1, 1), SOUTH_WEST(-1, 1), START(0, 0);

        final int x, z;

        Edge(int x, int z) { this.x = x; this.z = z; }

        public Edge next(boolean allowStart) {
            return values()[(ordinal() + 1) % (allowStart ? values().length : START.ordinal())];
        }
    }

    public static Footprint of(Track.Layout layout) {
        return new Footprint(0, 0, layout.width() - 1, layout.depth() - 1);
    }

    public static Footprint of(Track track) {
        var x = new IntSummaryStatistics();
        var z = new IntSummaryStatistics();
        for (var tile : track.tiles()) { x.accept(tile.x()); z.accept(tile.z()); }
        for (var prop : track.props()) { x.accept(prop.x()); z.accept(prop.z()); }
        return new Footprint(x.getMin(), z.getMin(), x.getMax(), z.getMax());
    }

    public boolean large() { return Math.max(east - west, south - north) >= 16; }

    /** Use a corner for a diagonal approach to a small set, otherwise the middle of the near edge. */
    public Edge near(double dx, double dz) {
        double ax = Math.abs(dx), az = Math.abs(dz);
        if (!large() && Math.min(ax, az) > .5 * Math.max(ax, az)) {
            if (dx > 0) return dz > 0 ? Edge.SOUTH_EAST : Edge.NORTH_EAST;
            return dz > 0 ? Edge.SOUTH_WEST : Edge.NORTH_WEST;
        }
        if (ax > az) return dx > 0 ? Edge.EAST : Edge.WEST;
        return dz > 0 ? Edge.SOUTH : Edge.NORTH;
    }

    public BlockPos offset(Edge edge) {
        if (edge == Edge.START) return BlockPos.ZERO;
        return new BlockPos(at(edge.x, west, east), 0, at(edge.z, north, south));
    }

    private static int at(int side, int low, int high) {
        return side < 0 ? low : side > 0 ? high : low + (high - low + 1) / 2;
    }

    public BlockPos origin(BlockPos target, Edge edge) { return target.subtract(offset(edge)); }

    public boolean contains(int x, int z) { return x >= west && x <= east && z >= north && z <= south; }
}
