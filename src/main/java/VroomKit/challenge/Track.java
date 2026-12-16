package VroomKit.challenge;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Geometry shared by built-in courses and player designs. A matching shape conveys no authority. */
public record Track(List<Tile> tiles, List<Prop> props) {
    public static final int LIMIT = 256;
    public static final int PROP_LIMIT = 192;
    public static final int HEIGHT = 16;

    public enum Part {
        LAUNCH("launch"), STRAIGHT("straight"), CORNER("corner"), TRAY("light_tray"),
        SLOPE("track_slope"), BRIDGE("bridge"),
        MEADOW("meadow", .25), PLANTER("planter", 1), LAMP("lamp", 2),
        WALL("wall", 2), ROOF("roof", 1), RIDGE("ridge", 1);

        public final String id, item;
        public final double height;

        Part(String item) { this(item, 0); }

        Part(String item, double height) {
            this.item = item;
            this.id = "vroomkit:" + item;
            this.height = height;
        }

        public boolean scenery() { return height > 0; }

        static Part fromId(String id) {
            for (var part : values()) if (part.id.equals(id)) return part;
            throw new IllegalArgumentException("Unknown track part");
        }
    }

    private static void checkCell(int x, int z) {
        if (x < -64 || x > 64 || z < -64 || z > 64) throw new IllegalArgumentException("Outside design limits");
    }

    public record Tile(int x, int z, Part part, int fromHalf, int toHalf) {
        public Tile(int x, int z, Part part) { this(x, z, part, 0, 0); }

        public Tile {
            checkCell(x, z);
            if (part.scenery() || Math.min(fromHalf, toHalf) < 0 || Math.max(fromHalf, toHalf) >= 2 * HEIGHT
                    || Math.abs(toHalf - fromHalf) != (part == Part.SLOPE ? 1 : 0)) {
                throw new IllegalArgumentException("Invalid road elevation");
            }
        }

        public int dx(Tile from) { return x - from.x; }
        public int dz(Tile from) { return z - from.z; }
        public double low() { return Math.min(fromHalf, toHalf) * .5; }
        public double high() { return Math.max(fromHalf, toHalf) * .5; }
        public Tile at(int x, int z) { return new Tile(x, z, part, fromHalf, toHalf); }
    }

    public record Prop(int x, int y, int z, Part part) {
        public Prop {
            checkCell(x, z);
            if (!part.scenery() || y < 0 || y + part.height > HEIGHT) {
                throw new IllegalArgumentException("Invalid scenery");
            }
        }
        public Prop at(int x, int z) { return new Prop(x, y, z, part); }
    }

    public Track(List<Tile> tiles) { this(tiles, List.of()); }

    public Track {
        if (tiles.size() < 2 || tiles.size() > LIMIT) throw new IllegalArgumentException("Invalid track length");
        tiles = List.copyOf(tiles);
        // Pre-layer world journals only stored tiles. Missing integer elevations read as zero.
        props = props == null ? List.of() : List.copyOf(props);
        if (props.size() > PROP_LIMIT || tiles.getFirst().fromHalf != 0 || tiles.getLast().toHalf != 0) {
            throw new IllegalArgumentException("Invalid endpoints or scenery count");
        }
        var cells = new HashSet<Integer>();
        for (int i = 0; i < tiles.size(); i++) {
            var tile = tiles.get(i);
            if (!cells.add(tile.x * 256 + tile.z)) throw new IllegalArgumentException("Repeated track cell");
            if (i > 0) {
                var from = tiles.get(i - 1);
                if (Math.abs(tile.dx(from)) + Math.abs(tile.dz(from)) != 1 || from.toHalf != tile.fromHalf) {
                    throw new IllegalArgumentException("Road ends must share an edge and height");
                }
            }
            var required = requiredPart(tiles, i);
            if (tile.part != required && !(required == Part.STRAIGHT
                    && (tile.part == Part.SLOPE || tile.part == Part.BRIDGE))) {
                throw new IllegalArgumentException("Part does not fit path");
            }
        }
        if (!props.isEmpty()) Scenery.validate(tiles, props);
    }

    /** The flat editor supplies an ordered path. Imported files must match these parts exactly. */
    static Track connect(List<Tile> path) {
        var fitted = new ArrayList<Tile>();
        for (int i = 0; i < path.size(); i++) {
            var point = path.get(i);
            fitted.add(new Tile(point.x, point.z, requiredPart(path, i)));
        }
        return new Track(fitted);
    }

    private static Part requiredPart(List<Tile> tiles, int i) {
        if (i == 0) return Part.LAUNCH;
        if (i == tiles.size() - 1) return Part.TRAY;
        var before = tiles.get(i - 1);
        var after = tiles.get(i + 1);
        return before.x == after.x || before.z == after.z ? Part.STRAIGHT : Part.CORNER;
    }

    /** Stable piece numbers survive all rotations. Road cells precede scenery, including overlapping X/Z. */
    public int size() { return tiles.size() + props.size(); }

    public Part part(int index) {
        return index < tiles.size() ? tiles.get(index).part() : props.get(index - tiles.size()).part();
    }

    public int layer(int index) {
        return index < tiles.size() ? (int) tiles.get(index).low() : props.get(index - tiles.size()).y();
    }

    public boolean layered() {
        return !props.isEmpty() || tiles.stream().anyMatch(t -> t.part == Part.SLOPE || t.part == Part.BRIDGE);
    }

    public Track roadOnly() { return props.isEmpty() ? this : new Track(tiles); }

    public Map<Part, Integer> bill() {
        var result = new EnumMap<Part, Integer>(Part.class);
        for (var tile : tiles) result.merge(tile.part, 1, Integer::sum);
        for (var prop : props) result.merge(prop.part, 1, Integer::sum);
        return Map.copyOf(result);
    }

    public Track relativeToStart() {
        var base = tiles.getFirst();
        return new Track(tiles.stream().map(t -> t.at(t.x - base.x, t.z - base.z)).toList(),
                props.stream().map(p -> p.at(p.x - base.x, p.z - base.z)).toList());
    }

    public Track clockwise(int offset) {
        return new Track(tiles.stream().map(t -> t.at(offset - t.z, t.x)).toList(),
                props.stream().map(p -> p.at(offset - p.z, p.x)).toList());
    }

    public record Layout(int width, int height, int depth, Track track) {
        public Layout {
            Objects.requireNonNull(track);
            if (width < 1 || height < 1 || depth < 1 || width > 64 || height > 64 || depth > 64) {
                throw new IllegalArgumentException("Invalid reserved volume");
            }
            for (var t : track.tiles) {
                if (t.x < 0 || t.x >= width || t.z < 0 || t.z >= depth || t.high() + 1 > height) {
                    throw new IllegalArgumentException("Track outside reserved volume");
                }
            }
            for (var p : track.props) {
                if (p.x < 0 || p.x >= width || p.z < 0 || p.z >= depth || p.y + p.part.height > height) {
                    throw new IllegalArgumentException("Scenery outside reserved volume");
                }
            }
        }

        /** The northwest footprint corner stays fixed. Travel directions follow the ordered cells. */
        public Layout clockwise() {
            return new Layout(depth, height, width, track.clockwise(depth - 1));
        }

        public List<Tile> tiles() { return track.tiles; }
    }
}
