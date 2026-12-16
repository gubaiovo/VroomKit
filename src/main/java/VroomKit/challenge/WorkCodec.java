package VroomKit.challenge;

import VroomKit.challenge.LocalWork.*;
import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static VroomKit.challenge.RouteJson.*;

/** Closed schemas, exact types and local coordinates. Never interpret paths, commands or registry names. */
public final class WorkCodec {
    private WorkCodec() {}

    public enum Issue { FORMAT, VERSION, FIELD, DEPENDENCY, PART, BOUNDS, PATH, IDENTITY, SHELL }

    public static final class Invalid extends IllegalArgumentException {
        public final Issue issue;

        Invalid(Issue issue) {
            super("Invalid local design: " + issue);
            this.issue = issue;
        }
    }

    /** Optional decor can only be substituted in a preview. No external identifier reaches the registry. */
    public record Preview(LocalWork work, String document, Map<String, Track.Part> replacements) {
        public Preview { replacements = Map.copyOf(replacements); }
    }

    private static final Pattern EXTERNAL = Pattern.compile("[a-z0-9_]{1,16}:[a-z_][a-z0-9_]{0,23}");

    static LocalWork read(String json) {
        return decode(json, null);
    }

    public static Preview preview(String json) {
        var replacements = new LinkedHashMap<String, Track.Part>();
        var work = decode(json, replacements);
        String document = replacements.isEmpty() ? work.json() : parse(json).toString();
        if (document.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > Studio.DOCUMENT) {
            throw new Invalid(Issue.BOUNDS);
        }
        return new Preview(work, document, replacements);
    }

    private static LocalWork decode(String json, Map<String, Track.Part> replacements) {
        try {
            var root = parse(json);
            if (!root.has("schema")) throw new Invalid(Issue.VERSION);
            int schema = number(root.get("schema"));
            var kind = text(root.get("kind"));
            if (schema != 1 && !(schema == 2 && kind.equals("car_shell"))) throw new Invalid(Issue.VERSION);
            switch (kind) {
                case "flat_route" -> checkFields(root, "parts");
                case "scene_route" -> checkFields(root, "parts", "props");
                case "route_markers" -> checkFields(root, "points", "goal");
                case "car_shell" -> {
                    if (schema == 1) checkFields(root, "board", "paint", "tires", "pieces");
                    else checkFields(root, "board", "paint", "tires", "pieces", "drive", "spring", "rules");
                }
                default -> throw new Invalid(Issue.VERSION);
            }
            var requirements = array(root, "requires", -1);
            if (requirements.size() != 1 || !text(requirements.get(0)).equals("vroomkit:" + kind + "_v" + schema)) {
                throw new Invalid(Issue.DEPENDENCY);
            }
            var design = switch (kind) {
                case "flat_route" -> road(root);
                case "scene_route" -> scene(root, replacements);
                case "route_markers" -> pins(root);
                case "car_shell" -> body(root, schema);
                default -> throw new Invalid(Issue.VERSION);
            };
            Parent parent = null;
            if (!root.get("parent").isJsonNull()) {
                var entry = fields(root.get("parent"), "workId", "revision", "credit");
                parent = new Parent(key(entry), text(entry.get("credit")));
            }
            try {
                return new LocalWork(key(root), text(root.get("title")), text(root.get("credit")), parent, design);
            } catch (IllegalArgumentException bad) {
                throw new Invalid(Issue.IDENTITY);
            }
        } catch (Invalid rejected) {
            throw rejected;
        } catch (IllegalArgumentException | IllegalStateException bad) {
            throw new Invalid(Issue.FORMAT);
        }
    }

    private static void checkFields(JsonObject root, String... extra) {
        var keys = new ArrayList<>(List.of("schema", "kind", "requires", "workId", "revision", "title", "credit", "parent"));
        keys.addAll(List.of(extra));
        if (root.size() != keys.size() || !root.keySet().containsAll(keys)) throw new Invalid(Issue.FIELD);
    }

    private static Key key(JsonObject obj) {
        return new Key(text(obj.get("workId")), number(obj.get("revision")));
    }

    private static Road road(JsonObject root) {
        var tiles = new ArrayList<Track.Tile>();
        for (var entry : array(root, "parts", -1)) {
            var obj = fields(entry, "offset", "part");
            var offset = array(obj, "offset", 3);
            var part = text(obj.get("part"));
            Track.Part type;
            try {
                type = Track.Part.fromId(part);
                require(!type.scenery() && type != Track.Part.SLOPE && type != Track.Part.BRIDGE);
            } catch (IllegalArgumentException bad) {
                throw new Invalid(Issue.PART);
            }
            try {
                require(number(offset.get(1)) == 0);
                tiles.add(new Track.Tile(number(offset.get(0)), number(offset.get(2)), type));
            } catch (IllegalArgumentException bad) {
                throw new Invalid(Issue.BOUNDS);
            }
        }
        try {
            return new Road(new Track(tiles));
        } catch (IllegalArgumentException bad) {
            throw new Invalid(Issue.PATH);
        }
    }

    private static Track.Part part(String id, boolean decor) {
        try {
            var type = Track.Part.fromId(id);
            require(type.scenery() == decor);
            return type;
        } catch (IllegalArgumentException bad) {
            throw new Invalid(Issue.PART);
        }
    }

    // Fixed-size tuples keep the longest allowed design inside a single request.
    private static Road scene(JsonObject root, Map<String, Track.Part> replacements) {
        var tiles = new ArrayList<Track.Tile>();
        var props = new ArrayList<Track.Prop>();
        try {
            for (var entry : array(root, "parts", -1)) {
                require(entry.isJsonArray() && entry.getAsJsonArray().size() == 5);
                var row = entry.getAsJsonArray();
                tiles.add(new Track.Tile(number(row.get(0)), number(row.get(1)), part(text(row.get(4)), false),
                        number(row.get(2)), number(row.get(3))));
            }
            for (var entry : array(root, "props", -1)) {
                require(entry.isJsonArray());
                var row = entry.getAsJsonArray();
                require(row.size() == 4 || row.size() == 5);
                var id = text(row.get(3));
                Track.Part material;
                if (row.size() == 4) {
                    material = part(id, true);
                } else {
                    if (replacements == null || !EXTERNAL.matcher(id).matches() || id.startsWith("vroomkit:")
                            || id.startsWith("minecraft:")) throw new Invalid(Issue.DEPENDENCY);
                    material = part(text(row.get(4)), true);
                    var prior = replacements.putIfAbsent(id, material);
                    if (prior != null && prior != material || replacements.size() > Studio.PAGE) {
                        throw new Invalid(Issue.DEPENDENCY);
                    }
                }
                props.add(new Track.Prop(number(row.get(0)), number(row.get(1)), number(row.get(2)), material));
            }
        } catch (Invalid rejected) {
            throw rejected;
        } catch (IllegalArgumentException malformed) {
            throw new Invalid(Issue.BOUNDS);
        }
        try {
            var track = new Track(tiles, props);
            require(track.layered());
            return new Road(track);
        } catch (IllegalArgumentException bad) {
            throw new Invalid(Issue.PATH);
        }
    }

    private static void writeScene(JsonObject root, Track track) {
        var tiles = new JsonArray();
        for (var t : track.tiles()) {
            var row = new JsonArray();
            row.add(t.x());
            row.add(t.z());
            row.add(t.fromHalf());
            row.add(t.toHalf());
            row.add(t.part().id);
            tiles.add(row);
        }
        root.add("parts", tiles);
        var props = new JsonArray();
        for (var p : track.props()) {
            var row = new JsonArray();
            row.add(p.x());
            row.add(p.y());
            row.add(p.z());
            row.add(p.part().id);
            props.add(row);
        }
        root.add("props", props);
    }

    private static Pins pins(JsonObject root) {
        var points = new ArrayList<Pin>();
        for (var entry : array(root, "points", -1)) {
            var xyz = array(fields(entry, "offset"), "offset", 3);
            points.add(new Pin(number(xyz.get(0)), number(xyz.get(1)), number(xyz.get(2))));
        }
        return new Pins(points, switch (text(root.get("goal"))) {
            case "stop" -> true;
            case "pass" -> false;
            default -> throw new Invalid(Issue.PATH);
        });
    }

    private static Body body(JsonObject root, int schema) {
        String model = text(root.get("board"));
        if (schema == 1 && !model.equals("vroomkit:short") || schema == 2 && number(root.get("rules")) != Tuning.RULES) {
            throw new Invalid(Issue.DEPENDENCY);
        }
        Tuning tuning;
        try {
            var board = Tuning.Board.fromId(model);
            var tires = Tires.fromId(text(root.get("tires")));
            tuning = schema == 1 ? Tuning.standard(board, tires)
                    : new Tuning(board, Tuning.Drive.fromId(text(root.get("drive"))), tires,
                            Tuning.Spring.fromId(text(root.get("spring"))));
        } catch (IllegalArgumentException bad) {
            throw new Invalid(Issue.PART);
        }
        var pieces = new ArrayList<Piece>();
        for (var entry : array(root, "pieces", -1)) {
            var obj = fields(entry, "part", "stud", "turn");
            var xyz = array(obj, "stud", 3);
            String id = text(obj.get("part"));
            var part = java.util.Arrays.stream(Part.values()).filter(p -> ("vroomkit:" + p.key()).equals(id))
                    .findFirst().orElseThrow(() -> new Invalid(Issue.PART));
            pieces.add(new Piece(part, number(xyz.get(0)), number(xyz.get(2)), number(xyz.get(1)), number(obj.get("turn"))));
        }
        try {
            var body = new Body(new Shell(pieces, tuning.board()), text(root.get("paint")), tuning);
            require(schema != 1 || body.legacy());
            return body;
        } catch (IllegalArgumentException bad) {
            throw new Invalid(Issue.SHELL);
        }
    }

    private static JsonObject identity(Key key, String credit) {
        var obj = new JsonObject();
        obj.addProperty("workId", key.workId());
        obj.addProperty("revision", key.revision());
        obj.addProperty("credit", credit);
        return obj;
    }

    private static JsonObject xyz(String name, int x, int y, int z) {
        var obj = new JsonObject();
        var xyz = new JsonArray();
        xyz.add(x);
        xyz.add(y);
        xyz.add(z);
        obj.add(name, xyz);
        return obj;
    }

    static String write(LocalWork work) {
        var root = identity(work.key(), work.credit());
        int schema = work.design() instanceof Body body && !body.legacy() ? 2 : 1;
        root.addProperty("schema", schema);
        root.addProperty("kind", work.design().kind());
        root.addProperty("title", work.title());
        var parent = work.parent();
        root.add("parent", parent == null ? JsonNull.INSTANCE : identity(parent.key(), parent.credit()));
        var dependencies = new JsonArray();
        dependencies.add("vroomkit:" + work.design().kind() + "_v" + schema);
        root.add("requires", dependencies);
        var pieces = new JsonArray();
        switch (work.design()) {
            case Road road when road.track().layered() -> writeScene(root, road.track());
            case Road road -> {
                for (var tile : road.track().tiles()) {
                    var part = xyz("offset", tile.x(), 0, tile.z());
                    part.addProperty("part", tile.part().id);
                    pieces.add(part);
                }
                root.add("parts", pieces);
            }
            case Pins pins -> {
                for (var pin : pins.points()) pieces.add(xyz("offset", pin.x(), pin.y(), pin.z()));
                root.add("points", pieces);
                root.addProperty("goal", pins.stop() ? "stop" : "pass");
            }
            case Body body -> {
                root.addProperty("board", body.tuning().board().id());
                if (schema >= 2) {
                    root.addProperty("rules", Tuning.RULES);
                    root.addProperty("drive", body.tuning().drive().id());
                    root.addProperty("spring", body.tuning().spring().id());
                }
                root.addProperty("paint", body.paint());
                root.addProperty("tires", "vroomkit:" + body.tires().item);
                for (var piece : body.shell().pieces()) {
                    var part = xyz("stud", piece.x(), piece.y(), piece.z());
                    part.addProperty("part", "vroomkit:" + piece.part().key());
                    part.addProperty("turn", piece.turn());
                    pieces.add(part);
                }
                root.add("pieces", pieces);
            }
        }
        return root.toString();
    }
}
