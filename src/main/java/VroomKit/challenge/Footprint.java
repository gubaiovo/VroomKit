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

    /** Put a flat straight under the crosshair, keeping the drawing on the far side of the player.
     * A sparse edge may overhang by up to two cells, but never across the approach to the tile. */
    public BlockPos drawingOrigin(BlockPos target, Edge edge, Track track) {
        var center = offset(edge);
        if (Math.abs(edge.x) + Math.abs(edge.z) != 1) return target.subtract(center);
        var best = center;
        int score = Integer.MAX_VALUE;
        for (var tile : track.tiles()) {
            if (tile.part() != Track.Part.STRAIGHT || tile.low() != 0) continue;
            int dx = tile.x() - center.getX(), dz = tile.z() - center.getZ();
            int depth = -(dx * edge.x + dz * edge.z);
            if (depth > 2 || depth > 0 && obstructed(track, tile, edge, depth)) continue;
            int distance = dx * dx + dz * dz + 8 * depth;
            if (distance < score) {
                best = new BlockPos(tile.x(), 0, tile.z());
                score = distance;
            }
        }
        return target.subtract(best);
    }

    private static boolean obstructed(Track track, Track.Tile tile, Edge edge, int depth) {
        for (int i = 1; i <= depth; i++) {
            int x = tile.x() + i * edge.x, z = tile.z() + i * edge.z;
            if (track.tiles().stream().anyMatch(t -> t.x() == x && t.z() == z)
                    || track.props().stream().anyMatch(p -> p.x() == x && p.z() == z)) return true;
        }
        return false;
    }

    private static int at(int side, int low, int high) {
        return side < 0 ? low : side > 0 ? high : low + (high - low + 1) / 2;
    }

    public BlockPos origin(BlockPos target, Edge edge) { return target.subtract(offset(edge)); }

    public boolean contains(int x, int z) { return x >= west && x <= east && z >= north && z <= south; }
}
