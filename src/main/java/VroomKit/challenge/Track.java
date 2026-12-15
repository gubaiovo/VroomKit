package VroomKit.challenge;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Geometry shared by built-in courses and player designs. A matching shape conveys no authority. */
public record Track(List<Tile> tiles) {
    public static final int LIMIT = 256;

    public enum Part {
        LAUNCH("launch"), STRAIGHT("straight"), CORNER("corner"), TRAY("light_tray");

        public final String id;

        Part(String path) {
            id = "vroomkit:" + path;
        }

        static Part fromId(String id) {
            for (var part : values()) if (part.id.equals(id)) return part;
            throw new IllegalArgumentException("Unknown track part");
        }
    }

    public record Tile(int x, int z, Part part) {
        public Tile {
            Objects.requireNonNull(part);
            if (x < -64 || x > 64 || z < -64 || z > 64) throw new IllegalArgumentException("Outside design limits");
        }

        public int dx(Tile from) { return x - from.x; }
        public int dz(Tile from) { return z - from.z; }
    }

    public Track {
        if (tiles.size() < 2 || tiles.size() > LIMIT) throw new IllegalArgumentException("Invalid track length");
        tiles = List.copyOf(tiles);
        var cells = new HashSet<Integer>();
        for (int i = 0; i < tiles.size(); i++) {
            var tile = tiles.get(i);
            if (!cells.add(tile.x * 256 + tile.z)) throw new IllegalArgumentException("Repeated track cell");
            if (i > 0) {
                var from = tiles.get(i - 1);
                if (Math.abs(tile.dx(from)) + Math.abs(tile.dz(from)) != 1) {
                    throw new IllegalArgumentException("Track cells must share an edge");
                }
            }
            if (tile.part != requiredPart(tiles, i)) throw new IllegalArgumentException("Part does not fit path");
        }
    }

    /** The editor supplies an ordered path. Imported files must still match these parts exactly. */
    static Track connect(List<Tile> path) {
        var fitted = new java.util.ArrayList<Tile>();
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

    public Map<Part, Integer> bill() {
        var result = new EnumMap<Part, Integer>(Part.class);
        for (var tile : tiles) result.merge(tile.part, 1, Integer::sum);
        return Map.copyOf(result);
    }

    public record Layout(int width, int height, int depth, Track track) {
        public Layout {
            if (width < 1 || height < 1 || depth < 1 || width > 64 || height > 64 || depth > 64) {
                throw new IllegalArgumentException("Invalid reserved volume");
            }
            for (var tile : track.tiles) {
                if (tile.x < 0 || tile.x >= width || tile.z < 0 || tile.z >= depth) {
                    throw new IllegalArgumentException("Track outside reserved volume");
                }
            }
        }

        /** The northwest footprint corner stays fixed. Travel directions follow the ordered cells. */
        public Layout clockwise() {
            var rotated = track.tiles.stream().map(t -> new Tile(depth - 1 - t.z, t.x, t.part)).toList();
            return new Layout(depth, height, width, new Track(rotated));
        }

        public List<Tile> tiles() { return track.tiles; }
    }
}
