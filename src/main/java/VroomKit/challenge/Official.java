package VroomKit.challenge;

import VroomKit.challenge.Track.Layout;
import VroomKit.challenge.Track.Part;
import VroomKit.challenge.Track.Prop;
import VroomKit.challenge.Track.Tile;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static VroomKit.challenge.RouteJson.*;

/** Only the catalog packaged with the mod can open a challenge. No data pack or player directory is scanned. */
public final class Official {
    public static final int MAX_STAGES = 32;
    public static final List<Official> ALL = catalog();
    public static final Official C01 = find("vroomkit:c01", 1);

    public record Manifest(String id, int version, Layout layout, List<Integer> checkpoints,
                           String car, String series, int cases, Map<Part, Integer> parts) {
        public Manifest {
            checkpoints = List.copyOf(checkpoints);
            parts = Map.copyOf(parts);
        }

        public CourseCar vehicle() { return CourseCar.from(car); }
        public int count() { return layout.tiles().size() + layout.track().props().size(); }
    }

    private final String key, title;
    private final Manifest manifest;
    private final List<Layout> orientations;

    private static String resource(String key) {
        String path = "/vroomkit/challenges/" + key + ".json";
        try (var stream = Official.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Missing built-in course " + path);
            var raw = stream.readNBytes(LIMIT + 1);
            require(raw.length <= LIMIT);
            return new String(raw, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Official> catalog() {
        var index = fields(parse(resource("index")), "stages");
        var ids = array(index, "stages", -1);
        require(!ids.isEmpty() && ids.size() <= MAX_STAGES);
        var seen = new HashSet<String>();
        var list = new ArrayList<Official>();
        for (var entry : ids) {
            String key = text(entry);
            require(key.matches("[a-z][a-z0-9_]{2,23}") && seen.add(key) && !key.equals("index"));
            list.add(new Official(key, resource(key)));
        }
        return List.copyOf(list);
    }

    private Official(String key, String input) {
        this.key = key;
        var root = parse(input);
        manifest = validate(key, root);
        title = text(root.get("title"));
        var turns = new ArrayList<Layout>();
        var layout = manifest.layout();
        for (int i = 0; i < 4; i++) {
            turns.add(layout);
            layout = layout.clockwise();
        }
        require(layout.equals(manifest.layout()));
        orientations = List.copyOf(turns);
    }

    public static Official find(String id, int version) {
        for (var stage : ALL) {
            if (stage.manifest.id().equals(id) && stage.manifest.version() == version) return stage;
        }
        throw new IllegalArgumentException("Unknown built-in course");
    }

    public String key() { return key; }
    public String title() { return title; }
    public String code() { return key.toUpperCase(java.util.Locale.ROOT); }
    public int page() { return ALL.indexOf(this); }
    public Official page(int delta) { return ALL.get(Math.floorMod(page() + delta, ALL.size())); }
    public Manifest manifest() { return manifest; }
    public Layout layout(int turns) { return orientations.get(turns); }

    static Manifest validate(String key, JsonObject root) {
        fields(root, "format", "id", "title", "version", "sizeXYZ", "car", "track", "checkpoints", "props", "reward", "easterEgg");
        require(text(root.get("format")).equals("vroomkit.design.stage.v1"));
        String id = text(root.get("id"));
        int version = number(root.get("version"));
        require(id.equals("vroomkit:" + key) && version == 1 && !text(root.get("title")).isBlank());
        LocalWork.printable(text(root.get("title")), 48);
        var size = array(root, "sizeXYZ", 3);
        var tiles = new ArrayList<Tile>();
        for (var element : array(root, "track", -1)) {
            var t = fields(element, "x", "z", "fromHalf", "toHalf", "item");
            tiles.add(new Tile(number(t.get("x")), number(t.get("z")), Part.fromId(text(t.get("item"))),
                    number(t.get("fromHalf")), number(t.get("toHalf"))));
        }
        var props = new ArrayList<Prop>();
        for (var element : array(root, "props", -1)) {
            var p = fields(element, "x", "y", "z", "item");
            props.add(new Prop(number(p.get("x")), number(p.get("y")), number(p.get("z")),
                    Part.fromId(text(p.get("item")))));
        }
        var track = new Track(tiles, props);
        Discovery.verify(id, root.get("easterEgg"), track);
        var layout = new Layout(number(size.get(0)), number(size.get(1)), number(size.get(2)), track);
        require(layout.height() >= 2 && layout.height() <= Track.HEIGHT);
        var gates = array(root, "checkpoints", -1).asList().stream().map(RouteJson::number).toList();
        require(!gates.isEmpty() && gates.size() <= 32);
        int last = 0;
        for (int gate : gates) {
            require(gate > last && gate < tiles.size() - 1 && tiles.get(gate).part() != Part.SLOPE);
            last = gate;
        }
        for (int i = 1; i < tiles.size(); i++) {
            if (tiles.get(i).part() == Part.CORNER) require(gates.contains(i));
        }

        var car = fields(root.get("car"), "id", "name", "board", "body", "tuning", "whole");
        String idCar = text(car.get("id"));
        var vehicle = CourseCar.from(idCar);
        var build = vehicle.model.tuning();
        require(text(car.get("name")).equals(vehicle.name) && text(car.get("board")).equals(build.board().key)
                && text(car.get("body")).equals(vehicle.shellId));
        require(car.get("whole").isJsonPrimitive() && car.getAsJsonPrimitive("whole").isBoolean()
                && car.get("whole").getAsBoolean());
        var tune = fields(car.get("tuning"), "tire", "drive", "spring");
        require(build.tires().item.equals("tire_" + text(tune.get("tire")))
                && build.drive().item.equals("drive_" + text(tune.get("drive")))
                && build.spring().item.equals("spring_" + text(tune.get("spring"))));

        var reward = fields(root.get("reward"), "case", "cases", "wholeCar", "parts");
        var series = text(reward.get("case"));
        int cases = number(reward.get("cases"));
        require(series.equals("vroomkit:starbridge_case") && cases == 1 && text(reward.get("wholeCar")).equals(idCar));
        require(reward.get("parts").isJsonObject());
        var expected = new EnumMap<Part, Integer>(Part.class);
        reward.getAsJsonObject("parts").entrySet().forEach(entry ->
                expected.put(Part.fromId(entry.getKey()), number(entry.getValue())));
        var bill = track.bill();
        require(bill.equals(expected));
        return new Manifest(id, version, layout, gates, idCar, series, cases, bill);
    }
}
