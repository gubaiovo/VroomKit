package VroomKit.client;

import VroomKit.challenge.RouteDraft;
import VroomKit.challenge.Track.Part;
import java.util.ArrayDeque;
import java.util.List;

/** Editor state is local. A two-click bridge is one undoable operation. */
final class RouteTools {
    enum Tool { ROAD, BRIDGE, SCENERY }

    static final List<Part> PALETTE = List.of(Part.MEADOW, Part.PLANTER, Part.LAMP, Part.RIDGE, Part.WALL, Part.ROOF);
    private final ArrayDeque<RouteDraft> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private int start = -1;
    private Tool tool = Tool.ROAD;
    private Part material = PALETTE.getFirst();
    private RouteDraft source, example;
    private int column, row;

    Tool tool() { return tool; }
    Part material() { return material; }
    int start() { return start; }

    void select(Tool next) {
        tool = next;
        cancel();
    }

    void material(Part part) {
        if (!part.scenery()) throw new IllegalArgumentException("Not scenery");
        material = part;
        cancel();
    }

    boolean cancel() {
        boolean selected = start >= 0;
        start = -1;
        source = null;
        return selected;
    }

    RouteDraft preview(RouteDraft draft, int x, int z) {
        if (source == draft && column == x && row == z) return example;
        source = draft;
        column = x;
        row = z;
        try {
            int i = draft.index(x, z);
            example = switch (tool) {
                case ROAD -> draft.click(x, z, false);
                case BRIDGE -> draft.bridge(start < 0 ? i : start, i);
                case SCENERY -> draft.decorate(x, z, material, false);
            };
        } catch (IllegalArgumentException invalid) {
            example = null;
        }
        return example;
    }

    RouteDraft click(RouteDraft draft, int x, int z, boolean remove) {
        if (remove && cancel()) return draft;
        RouteDraft next;
        if (!remove) {
            next = preview(draft, x, z);
            if (next == null) throw new IllegalArgumentException("Invalid edit");
            if (tool == Tool.BRIDGE && start < 0) {
                start = draft.index(x, z);
                source = null;
                return draft;
            }
        } else {
            next = switch (tool) {
                case ROAD -> draft.click(x, z, true);
                case BRIDGE -> draft.flatten(draft.index(x, z));
                case SCENERY -> draft.decorate(x, z, material, true);
            };
        }
        return change(draft, next);
    }

    RouteDraft change(RouteDraft draft, RouteDraft next) {
        cancel();
        if (!draft.equals(next)) {
            undo.push(draft);
            if (undo.size() > 64) undo.removeLast();
            redo.clear();
        }
        if (next.path().size() == 1 || next.markers()) tool = Tool.ROAD;
        return next;
    }

    RouteDraft history(RouteDraft current, boolean forward) {
        if (cancel()) return current;
        var from = forward ? redo : undo;
        var to = forward ? undo : redo;
        if (from.isEmpty()) return current;
        to.push(current);
        var next = from.pop();
        if (next.path().size() == 1 || next.markers()) tool = Tool.ROAD;
        return next;
    }
}
