package VroomKit.challenge;

import VroomKit.challenge.Track.Part;
import VroomKit.challenge.Track.Prop;
import VroomKit.challenge.Track.Tile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.network.RegistryFriendlyByteBuf;

/** Paid pieces on one immutable plan. A missing slot has no geometry, support or refund. */
public record SiteParts(Map<Integer, Part> pieces) {
    public static final SiteParts EMPTY = new SiteParts(Map.of());
    private static final int LIMIT = Track.LIMIT + Track.PROP_LIMIT;

    public enum Group {
        ROAD, SCENERY, LEVEL, ALL;

        public boolean includes(Track plan, int index, int level) {
            return switch (this) {
                case ROAD -> index < plan.tiles().size();
                case SCENERY -> index >= plan.tiles().size();
                case LEVEL -> plan.layer(index) == level;
                case ALL -> true;
            };
        }
    }

    public SiteParts {
        if (pieces.size() > LIMIT) throw new IllegalArgumentException("Too many pieces");
        for (var entry : pieces.entrySet()) {
            if (entry.getKey() < 0 || entry.getKey() >= LIMIT || entry.getValue() == null) {
                throw new IllegalArgumentException("Invalid piece");
            }
        }
        pieces = Collections.unmodifiableMap(new TreeMap<>(pieces));
    }

    public boolean has(int index) { return pieces.containsKey(index); }
    public boolean empty() { return pieces.isEmpty(); }

    public Map<String, Integer> bill() {
        var bill = new HashMap<String, Integer>();
        pieces.values().forEach(part -> bill.merge(part.item, 1, Integer::sum));
        return Map.copyOf(bill);
    }

    public SiteParts set(Track plan, int index, Part part) {
        if (index < 0 || index >= plan.size()) throw new IllegalArgumentException("Invalid target");
        var next = new TreeMap<>(pieces);
        if (part == null) next.remove(index);
        else next.put(index, part);
        return checked(plan, next);
    }

    /** A replacement occupies its slot even when the material differs from the drawing. */
    public Map<Part, Integer> remaining(Track plan, Group group, int level) {
        var needed = new EnumMap<Part, Integer>(Part.class);
        for (int i = 0; i < plan.size(); i++) {
            if (!has(i) && group.includes(plan, i, level)) needed.merge(plan.part(i), 1, Integer::sum);
        }
        return Collections.unmodifiableMap(needed);
    }

    public SiteParts fill(Track plan, Group group, int level) {
        var next = new TreeMap<>(pieces);
        for (int i = 0; i < plan.size(); i++) {
            if (group.includes(plan, i, level)) next.putIfAbsent(i, plan.part(i));
        }
        return checked(plan, next);
    }

    private static SiteParts checked(Track plan, Map<Integer, Part> next) {
        var result = new SiteParts(next);
        result.resolve(plan);
        return result;
    }

    /** A replacement must fit both the full plan and the supports currently installed. */
    public Track resolve(Track plan) {
        var tiles = new ArrayList<>(plan.tiles());
        var props = new ArrayList<>(plan.props());
        for (var entry : pieces.entrySet()) {
            int i = entry.getKey();
            var part = entry.getValue();
            if (i >= plan.size()) throw new IllegalArgumentException("Piece outside plan");
            if (part == plan.part(i)) continue;
            if (i < tiles.size()) {
                var t = tiles.get(i);
                if (t.low() != 0 || t.high() != 0 || part != Part.BRIDGE && part != Part.STRAIGHT) {
                    throw new IllegalArgumentException("Incompatible track piece");
                }
                tiles.set(i, new Tile(t.x(), t.z(), part));
            } else {
                int k = i - tiles.size();
                var p = props.get(k);
                props.set(k, new Prop(p.x(), p.y(), p.z(), part));
            }
        }
        var resolved = new Track(tiles, props);
        var installed = scenery(resolved);
        if (installed.size() != props.size() && !installed.isEmpty()) Scenery.validate(tiles, installed);
        return resolved;
    }

    private List<Prop> scenery(Track resolved) {
        var chosen = new ArrayList<Prop>();
        for (int i = 0; i < resolved.props().size(); i++) {
            if (has(i + resolved.tiles().size())) chosen.add(resolved.props().get(i));
        }
        return chosen;
    }

    /** The blueprint format requires a connected route. Unfinished road cells remain on the drawing. */
    public Track blueprint(Track plan) {
        var resolved = resolve(plan);
        return new Track(resolved.tiles(), scenery(resolved));
    }

    public boolean original(Track plan, boolean roadOnly) {
        int count = roadOnly ? plan.tiles().size() : plan.size();
        if (pieces.size() != count) return false;
        for (int i = 0; i < count; i++) if (pieces.get(i) != plan.part(i)) return false;
        return true;
    }

    public static SiteParts read(RegistryFriendlyByteBuf in) {
        int n = in.readVarInt();
        if (n < 0 || n > LIMIT) throw new IllegalArgumentException("Invalid piece count");
        var slots = new TreeMap<Integer, Part>();
        for (int i = 0; i < n; i++) {
            if (slots.put(in.readVarInt(), in.readEnum(Part.class)) != null) {
                throw new IllegalArgumentException("Duplicate piece");
            }
        }
        return new SiteParts(slots);
    }

    public void write(RegistryFriendlyByteBuf out) {
        out.writeVarInt(pieces.size());
        pieces.forEach((i, p) -> { out.writeVarInt(i); out.writeEnum(p); });
    }
}
