package VroomKit.client;

import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import java.util.ArrayList;
import java.util.Arrays;

/** Plan coordinates are fixed to the car. Its nose points right, its right side down. */
final class WorkshopPlan {
    static final int AUTO = -1;

    record Placement(Piece piece, Shell.Conflict conflict, boolean full) {
        boolean allowed() {
            return !full && conflict == null;
        }
    }

    private final Shell shell;
    private Placement cached;
    private int cachedLayer;
    private final int[] profile = new int[Shell.LAYERS];
    private final int[] cells;
    final Grid grid;

    /** The same rectangle drives drawing, scissoring, hover and click. */
    record Grid(int columns, int size) {
        int left() { return 335 - columns * size / 2; }
        int right() { return left() + columns * size; }
        int top() { return 114 - Shell.WIDTH * size / 2; }
        int bottom() { return top() + Shell.WIDTH * size; }
        int row(int y) { return (y - top()) / size; }
        int column(int x) { return columns - 1 - (x - left()) / size; }
        boolean contains(int x, int y) {
            return x >= left() && x < right() && y >= top() && y < bottom();
        }
    }

    WorkshopPlan(Shell shell) {
        this.shell = shell;
        grid = new Grid(shell.length(), 216 / shell.length());
        cells = new int[Shell.LAYERS * Shell.WIDTH * shell.length()];
        Arrays.fill(cells, -1);
        for (int i = 0; i < shell.pieces().size(); i++) {
            var p = shell.pieces().get(i);
            for (int y = p.y(); y < Math.min(Shell.LAYERS, p.top()); y++) {
                for (int z = p.z(); z < Math.min(shell.length(), p.z() + p.length()); z++) {
                    profile[y] |= 1 << z;
                    for (int x = p.x(); x < Math.min(Shell.WIDTH, p.x() + p.width()); x++) {
                        cells[index(x, z, y)] = i;
                    }
                }
            }
        }
    }

    boolean occupied(int z, int layer) {
        return (profile[layer] & (1 << z)) != 0;
    }

    private int index(int x, int z, int y) {
        return (y * shell.length() + z) * Shell.WIDTH + x;
    }

    // On a manual slice the dimmed support is a reference only. It must not be removable through the slice.
    int pick(int x, int z, int layer) {
        return layer == AUTO ? highest(x, z, Shell.LAYERS - 1) : cells[index(x, z, layer)];
    }

    int highest(int x, int z, int ceiling) {
        for (int y = ceiling; y >= 0; y--) {
            int piece = cells[index(x, z, y)];
            if (piece >= 0) return piece;
        }
        return -1;
    }

    static int rotate(int turn, int direction) {
        return Math.floorMod(turn + direction, 4);
    }

    static int step(int layer, int snapped, int direction) {
        int start = layer == AUTO && snapped >= 0 ? snapped : layer;
        return Math.clamp(start + direction, AUTO, Shell.LAYERS - 1);
    }

    Placement preview(Part part, int x, int z, int turn, int layer) {
        if (cached != null && cachedLayer == layer) {
            var p = cached.piece();
            if (p.part() == part && p.x() == x && p.z() == z && p.turn() == turn) return cached;
        }
        cached = calculate(part, x, z, turn, layer);
        cachedLayer = layer;
        return cached;
    }

    private Placement calculate(Part part, int x, int z, int turn, int layer) {
        var base = new Piece(part, x, z, 0, turn);
        int bottom = layer;
        if (layer == AUTO) {
            bottom = 0;
            for (var p : shell.pieces()) {
                if (p.x() < x + base.width() && p.x() + p.width() > x
                        && p.z() < z + base.length() && p.z() + p.length() > z) {
                    bottom = Math.max(bottom, p.top());
                }
            }
        }
        var next = new Piece(part, x, z, Math.min(Shell.LAYERS, bottom), turn);
        if (shell.pieces().size() >= Shell.LIMIT) return new Placement(next, null, true);
        // Use the same clearance and connectivity rules as saving, without changing the draft or its history.
        var pieces = new ArrayList<>(shell.pieces());
        pieces.add(next);
        return new Placement(next, new Shell(pieces, shell.board()).conflicts().get(pieces.size() - 1), false);
    }
}
