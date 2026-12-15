package VroomKit.workshop;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static VroomKit.workshop.Part.*;

/** Cosmetic geometry only. Driving never reads the number, shape or mass of these parts. */
public record Shell(List<Piece> pieces) {
    public static final int WIDTH = 8, LENGTH = 14, LAYERS = 6;
    public static final int LIMIT = 128;
    public static final Shell EMPTY = new Shell(List.of());
    public static final Shell STOCK = new Shell(List.of(
            new Piece(TILE, 2, 0, 0, 0), new Piece(TILE, 4, 0, 0, 0),
            new Piece(TILE, 2, 2, 0, 0), new Piece(TILE, 4, 2, 0, 0),
            new Piece(BRICK, 2, 4, 0, 0), new Piece(BRICK, 4, 4, 0, 0),
            new Piece(BRICK, 0, 6, 0, 0), new Piece(BRICK, 2, 6, 0, 0),
            new Piece(BRICK, 4, 6, 0, 0), new Piece(BRICK, 6, 6, 0, 0),
            new Piece(BRICK, 2, 8, 0, 0), new Piece(BRICK, 4, 8, 0, 0),
            new Piece(SLOPE, 2, 10, 0, 2), new Piece(SLOPE, 4, 10, 0, 2),
            new Piece(WINDOW, 2, 5, 2, 0), new Piece(WINDOW, 2, 8, 2, 0),
            new Piece(TILE, 2, 5, 3, 0), new Piece(TILE, 4, 5, 3, 0),
            new Piece(TILE, 2, 7, 3, 0), new Piece(TILE, 4, 7, 3, 0),
            new Piece(LIGHT, 1, 0, 0, 0), new Piece(LIGHT, 6, 0, 0, 0))).checked();

    public enum Conflict { EDGE, WHEEL, CAMERA, OVERLAP, FLOATING }

    public Shell {
        if (pieces.size() > LIMIT) throw new IllegalArgumentException("Too many shell pieces");
        pieces = List.copyOf(pieces);
    }

    public Shell checked() {
        if (!conflicts().isEmpty()) throw new IllegalArgumentException("Shell does not fit");
        return this;
    }

    public static Shell unpack(int[] codes) {
        if (codes.length > LIMIT) throw new IllegalArgumentException("Oversized shell");
        return new Shell(Arrays.stream(codes).mapToObj(Piece::unpack).toList());
    }

    public int[] packed() {
        return pieces.stream().mapToInt(Piece::packed).toArray();
    }

    /** Reattaching a light changes edit order, not the assembled model. */
    public boolean sameLayout(Shell other) {
        if (pieces.size() != other.pieces.size()) return false;
        var a = packed();
        var b = other.packed();
        Arrays.sort(a);
        Arrays.sort(b);
        return Arrays.equals(a, b);
    }

    public static Conflict reserved(int x, int z, int y) {
        if (x < 0 || z < 0 || y < 0 || x >= WIDTH || z >= LENGTH || y >= LAYERS) return Conflict.EDGE;
        if (y < 2 && (x < 2 || x >= 6) && (z >= 1 && z <= 4 || z >= 9 && z <= 12)) return Conflict.WHEEL;
        if (x >= 3 && x <= 4 && z <= 4 && y >= 3) return Conflict.CAMERA;
        return null;
    }

    public Map<Integer, Conflict> conflicts() {
        var bad = new LinkedHashMap<Integer, Conflict>();
        var cells = new int[WIDTH * LENGTH * LAYERS];
        Arrays.fill(cells, -1);
        for (int i = 0; i < pieces.size(); i++) {
            var p = pieces.get(i);
            if (p.x() + p.width() > WIDTH || p.z() + p.length() > LENGTH || p.top() > LAYERS) {
                bad.put(i, Conflict.EDGE);
                continue;
            }
            for (int z = p.z(); z < p.z() + p.length(); z++) {
                for (int x = p.x(); x < p.x() + p.width(); x++) {
                    for (int y = p.y(); y < p.top(); y++) {
                        var reason = reserved(x, z, y);
                        if (reason != null) bad.putIfAbsent(i, reason);
                        int key = (y * LENGTH + z) * WIDTH + x;
                        if (cells[key] != -1) {
                            bad.putIfAbsent(cells[key], Conflict.OVERLAP);
                            bad.putIfAbsent(i, Conflict.OVERLAP);
                        } else cells[key] = i;
                    }
                }
            }
        }
        var anchored = new boolean[pieces.size()];
        var pending = new ArrayDeque<Piece>();
        for (int i = 0; i < pieces.size(); i++) {
            if (pieces.get(i).y() == 0 && !bad.containsKey(i)) {
                anchored[i] = true;
                pending.add(pieces.get(i));
            }
        }
        while (!pending.isEmpty()) {
            var support = pending.removeFirst();
            for (int i = 0; i < pieces.size(); i++) {
                if (!anchored[i] && !bad.containsKey(i) && support.joins(pieces.get(i))) {
                    anchored[i] = true;
                    pending.add(pieces.get(i));
                }
            }
        }
        for (int i = 0; i < pieces.size(); i++) {
            if (!anchored[i]) bad.putIfAbsent(i, Conflict.FLOATING);
        }
        return Map.copyOf(bad);
    }

    /** Positive quantities are required, negative quantities must be returned. */
    public Map<Part, Integer> costFrom(Shell before) {
        var result = new EnumMap<Part, Integer>(Part.class);
        for (var p : before.pieces) result.merge(p.part(), -1, Integer::sum);
        for (var p : pieces) result.merge(p.part(), 1, Integer::sum);
        result.values().removeIf(value -> value == 0);
        return result;
    }
}
