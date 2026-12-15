package VroomKit.challenge;

import VroomKit.challenge.Track.Part;
import VroomKit.challenge.Track.Tile;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.regex.Pattern;

import static VroomKit.challenge.RouteJson.*;

/** Read-only import. Keep only a plain caption and geometry, never a catalog entry or a world position. */
public record RoutePreview(String title, Track track) {
    public static final int MAX_BYTES = RouteJson.LIMIT;
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{3,48}");

    public static RoutePreview read(String document) {
        var root = fields(parse(document), "schema", "kind", "requires", "workId", "revision", "title",
                "credit", "parent", "parts");
        require(number(root.get("schema")) == 1 && text(root.get("kind")).equals("flat_route"));
        require(text(array(root, "requires", 1).get(0)).equals("vroomkit:flat_route_v1"));
        String work = identity(root.get("workId"), root.get("revision"), root.get("credit"));
        String title = printable(root.get("title"), 48);
        require(!title.isBlank());
        if (!root.get("parent").isJsonNull()) {
            var parent = fields(root.get("parent"), "workId", "revision", "credit");
            require(!work.equals(identity(parent.get("workId"), parent.get("revision"), parent.get("credit"))));
        }
        var tiles = new ArrayList<Tile>();
        for (var entry : array(root, "parts", -1)) {
            var obj = fields(entry, "offset", "part");
            var offset = array(obj, "offset", 3);
            require(number(offset.get(1)) == 0);
            tiles.add(new Tile(number(offset.get(0)), number(offset.get(2)), Part.fromId(text(obj.get("part")))));
        }
        var track = new Track(tiles);
        require(tiles.getFirst().x() == 0 && tiles.getFirst().z() == 0);
        return new RoutePreview(title, track);
    }

    private static String identity(JsonElement work, JsonElement revision, JsonElement author) {
        String id = text(work);
        require(ID.matcher(id).matches() && number(revision) >= 1);
        printable(author, 40);
        return id;
    }

    private static String printable(JsonElement element, int limit) {
        String value = text(element);
        require(value.codePointCount(0, value.length()) <= limit && value.codePoints().noneMatch(c ->
                Character.isISOControl(c) || c == '§' || Character.getType(c) == Character.FORMAT
                        || Character.getType(c) == Character.SURROGATE || Character.getType(c) == Character.LINE_SEPARATOR
                        || Character.getType(c) == Character.PARAGRAPH_SEPARATOR));
        return value;
    }
}
