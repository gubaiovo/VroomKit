package VroomKit.challenge;

import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.workshop.Materials;
import VroomKit.workshop.Shell;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Portable design data only. A revision describes what to make, never who owns a physical item. */
public record LocalWork(Key key, String title, String credit, Parent parent, Design design) {
    public static final int MAX_BYTES = RouteJson.LIMIT;
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{3,48}");

    public record Key(String workId, int revision) {
        public Key {
            if (!ID.matcher(workId).matches() || revision < 1) throw new IllegalArgumentException("Invalid work ID");
        }
        public static Key fresh() { return new Key("wk_" + UUID.randomUUID().toString().replace("-", ""), 1); }
        public String code() { return workId.length() <= 13 ? workId : workId.substring(0, 11); }
    }

    public record Parent(Key key, String credit) {
        public Parent {
            Objects.requireNonNull(key);
            printable(credit, 40);
        }
    }

    public LocalWork {
        Objects.requireNonNull(key);
        Objects.requireNonNull(design);
        printable(title, 48);
        printable(credit, 40);
        if (title.isBlank() || parent != null && parent.key.workId.equals(key.workId)) {
            throw new IllegalArgumentException("Blank title or cyclic source");
        }
    }

    public static void printable(String value, int limit) {
        if (value.codePointCount(0, value.length()) > limit || value.codePoints().anyMatch(c ->
                Character.isISOControl(c) || c == '§' || Character.getType(c) == Character.FORMAT
                        || Character.getType(c) == Character.SURROGATE || Character.getType(c) == Character.LINE_SEPARATOR
                        || Character.getType(c) == Character.PARAGRAPH_SEPARATOR)) {
            throw new IllegalArgumentException("Invalid display text");
        }
    }

    public LocalWork fork(String label, String alias, Design edited) {
        return new LocalWork(Key.fresh(), label, alias, new Parent(key, credit), edited);
    }

    public LocalWork revise(String label, String alias, Design edited) {
        if (key.revision == Integer.MAX_VALUE) throw new IllegalArgumentException("No more revisions");
        return new LocalWork(new Key(key.workId, key.revision + 1), label, alias, parent, edited);
    }

    public sealed interface Design permits Road, Pins, Body {
        String kind();
        Map<String, Integer> bill();
    }

    public static LocalWork example(Official stage) {
        var layout = stage.layout(0).track().relativeToStart();
        return new LocalWork(new Key("wk_example_" + stage.key(), stage.manifest().version()),
                stage.title(), "VroomKit", null, new Road(layout));
    }

    public boolean compatible(LocalWork other) {
        return design.getClass() == other.design.getClass();
    }

    public record Road(Track track) implements Design {
        public Road {
            var first = track.tiles().getFirst();
            if (first.x() != 0 || first.z() != 0) throw new IllegalArgumentException("Expected a local launch");
        }
        @Override public String kind() { return track.layered() ? "scene_route" : "flat_route"; }

        public boolean hasScenery() { return !track.props().isEmpty(); }
        public Road roadOnly() { return hasScenery() ? new Road(track.roadOnly()) : this; }
        @Override public Map<String, Integer> bill() {
            var result = new LinkedHashMap<String, Integer>();
            track.bill().forEach((part, count) -> result.put(part.item, count));
            return Map.copyOf(result);
        }

        public Road clockwise() {
            return new Road(track.clockwise(0));
        }

        /** Reflect the suffix across the approach to a bend, retaining all segment lengths. */
        public Road turn(int index) {
            var tiles = new ArrayList<>(track.tiles());
            var corner = tiles.get(index);
            if (corner.part() != Track.Part.CORNER) throw new IllegalArgumentException("Not a bend");
            boolean alongX = corner.x() != tiles.get(index - 1).x();
            for (int i = index + 1; i < tiles.size(); i++) {
                var tile = tiles.get(i);
                tiles.set(i, tile.at(alongX ? tile.x() : 2 * corner.x() - tile.x(),
                        alongX ? 2 * corner.z() - tile.z() : tile.z()));
            }
            return new Road(new Track(tiles, track.props()));
        }
    }

    public record Pin(int x, int y, int z) {
        public Pin {
            if (x < -128 || x > 128 || z < -128 || z > 128 || y < -32 || y > 32) {
                throw new IllegalArgumentException("Marker out of range");
            }
        }
        public Pin clockwise() { return new Pin(-z, y, x); }
    }

    /** Only the order, local offsets and goal are portable. Markers are virtual and have no salvage value. */
    public record Pins(List<Pin> points, boolean stop) implements Design {
        public static final int LIMIT = 64;
        public Pins {
            points = List.copyOf(points);
            if (points.size() < 2 || points.size() > LIMIT || new HashSet<>(points).size() != points.size()
                    || !points.getFirst().equals(new Pin(0, 0, 0))) throw new IllegalArgumentException("Invalid markers");
        }
        @Override public String kind() { return "route_markers"; }
        @Override public Map<String, Integer> bill() { return Map.of(); }
        public Pins clockwise() { return new Pins(points.stream().map(Pin::clockwise).toList(), stop); }
    }

    public record Body(Shell shell, String paint, Tuning tuning) implements Design {
        public Body(Shell shell, String paint, Tires tires) {
            this(shell, paint, Tuning.standard(shell.board(), tires));
        }
        public Tires tires() { return tuning.tires(); }
        public boolean legacy() {
            return !paint.equals("honey") && !paint.equals("tangerine")
                    && tuning.equals(Tuning.standard(Tuning.Board.SHORT, tires()));
        }

        public Body {
            if (shell.board() != tuning.board()) throw new IllegalArgumentException("Wrong board");
            shell.checked();
            if (!Set.of("amber", "cyan", "red", "mint", "cobalt", "ivory", "honey", "tangerine").contains(paint)) {
                throw new IllegalArgumentException("Unknown paint");
            }
        }
        @Override public String kind() { return "car_shell"; }
        @Override public Map<String, Integer> bill() {
            var stock = Tuning.standard(tuning.board(), Tires.ROAD);
            var result = new LinkedHashMap<>(Materials.delta(Shell.stock(tuning.board()), shell, stock, tuning));
            // A crafted box pairs with a car immediately. Charge its ingredients, never an existing kit.
            result.put("planks", tuning.board() == Tuning.Board.LONG ? 2 : 1);
            result.put("iron_ingot", 1);
            result.put("redstone", 1);
            return Map.copyOf(result);
        }
    }

    public static LocalWork read(String json) { return WorkCodec.read(json); }
    public String json() { return WorkCodec.write(this); }
}
