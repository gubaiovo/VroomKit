package VroomKit.workshop;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A local edit history. Only an explicit save can affect a garage or an inventory. */
public final class Draft {
    private static final int HISTORY = 80;
    private final ArrayDeque<Shell> undo = new ArrayDeque<>();
    private final ArrayDeque<Shell> redo = new ArrayDeque<>();
    private Shell current;
    private Map<Integer, Shell.Conflict> issues;

    public Draft(Shell shell) {
        show(shell);
    }

    public Shell current() {
        return current;
    }

    public Map<Integer, Shell.Conflict> issues() {
        return issues;
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public boolean add(Piece piece) {
        if (current.pieces().size() >= Shell.LIMIT) return false;
        var next = new ArrayList<>(current.pieces());
        next.add(piece);
        replace(new Shell(next));
        return true;
    }

    public void remove(int index) {
        var next = new ArrayList<>(current.pieces());
        next.remove(index);
        replace(new Shell(next));
    }

    public void replace(Shell shell) {
        if (shell.equals(current)) return;
        if (undo.size() == HISTORY) undo.removeFirst();
        undo.addLast(current);
        redo.clear();
        show(shell);
    }

    public void undo() {
        if (!canUndo()) return;
        redo.addLast(current);
        show(undo.removeLast());
    }

    public void redo() {
        if (!canRedo()) return;
        undo.addLast(current);
        show(redo.removeLast());
    }

    private void show(Shell shell) {
        current = shell;
        issues = shell.conflicts();
    }

    public static Shell cat() {
        var pieces = new ArrayList<>(Shell.STOCK.pieces());
        pieces.addAll(List.of(new Piece(Part.CURVE_SHELL, 2, 1, 1, 0),
                new Piece(Part.SLOPE, 1, 6, 4, 1), new Piece(Part.SLOPE, 5, 6, 4, 3)));
        return new Shell(pieces).checked();
    }
}
