package VroomKit.challenge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** The route formats contain only objects, arrays, text, booleans, null and bounded integers. */
final class RouteJson {
    static final int LIMIT = 64 * 1024;

    private RouteJson() {}

    static JsonObject parse(String json) {
        require(json.length() <= LIMIT && json.getBytes(StandardCharsets.UTF_8).length <= LIMIT);
        try (var reader = new JsonReader(new StringReader(json))) {
            reader.setStrictness(Strictness.STRICT);
            var root = read(reader, 0);
            require(root.isJsonObject() && reader.peek() == JsonToken.END_DOCUMENT);
            return root.getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid route syntax", e);
        }
    }

    private static JsonElement read(JsonReader in, int depth) throws IOException {
        require(depth <= 8);
        return switch (in.peek()) {
            case BEGIN_OBJECT -> {
                var result = new JsonObject();
                in.beginObject();
                while (in.hasNext()) {
                    var name = in.nextName();
                    require(result.size() < 32 && !result.has(name));
                    result.add(name, read(in, depth + 1));
                }
                in.endObject();
                yield result;
            }
            case BEGIN_ARRAY -> {
                var result = new JsonArray();
                in.beginArray();
                while (in.hasNext()) {
                    require(result.size() < Track.LIMIT);
                    result.add(read(in, depth + 1));
                }
                in.endArray();
                yield result;
            }
            case STRING -> new JsonPrimitive(in.nextString());
            case NUMBER -> new JsonPrimitive(Integer.parseInt(in.nextString()));
            case BOOLEAN -> new JsonPrimitive(in.nextBoolean());
            case NULL -> { in.nextNull(); yield JsonNull.INSTANCE; }
            default -> throw new IllegalArgumentException("Unexpected route token");
        };
    }

    static JsonObject fields(JsonElement element, String... names) {
        require(element != null && element.isJsonObject());
        var obj = element.getAsJsonObject();
        require(obj.keySet().equals(Set.of(names)));
        return obj;
    }

    static JsonArray array(JsonObject obj, String name, int count) {
        var value = obj.get(name);
        require(value.isJsonArray() && (count < 0 || value.getAsJsonArray().size() == count));
        return value.getAsJsonArray();
    }

    static String text(JsonElement value) {
        require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isString());
        return value.getAsString();
    }

    static int number(JsonElement value) {
        require(value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber());
        return value.getAsInt();
    }

    static void require(boolean condition) {
        if (!condition) throw new IllegalArgumentException("Invalid route document");
    }
}
