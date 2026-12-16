package VroomKit.workshop;

import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A local edit history. Only an explicit save can affect a garage or an inventory. */
public final class Draft {
    private static final int HISTORY = 80;
    private record Build(Shell body, Tuning tuning) {
        Build {
            if (body.board() != tuning.board()) throw new IllegalArgumentException("Wrong board");
        }
    }
    private final ArrayDeque<Build> undo = new ArrayDeque<>();
    private final ArrayDeque<Build> redo = new ArrayDeque<>();
    private Build current;
    private Map<Integer, Shell.Conflict> issues;

    public Draft(Shell shell) {
        this(shell, Tires.ROAD);
    }

    public Draft(Shell shell, Tires tires) {
        this(shell, Tuning.standard(shell.board(), tires));
    }

    public Draft(Shell shell, Tuning tuning) {
        show(new Build(shell, tuning));
    }

    public Shell current() {
        return current.body();
    }

    public Tuning tuning() { return current.tuning(); }
    public Tires tires() { return tuning().tires(); }

    public void swapTires() {
        tune(tuning().withTires(tires() == Tires.ROAD ? Tires.TREAD : Tires.ROAD));
    }

    public void tune(Tuning set) { replace(new Build(current(), set)); }

    public void transfer(Shell.Transfer preview) {
        if (!current().equals(preview.source())) throw new IllegalArgumentException("Preview expired");
        replace(new Build(preview.kept(), tuning().withBoard(preview.kept().board())));
    }

    public void restore(Assembly saved) { replace(new Build(saved.body(), saved.tuning())); }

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
        if (current().pieces().size() >= Shell.LIMIT) return false;
        var next = new ArrayList<>(current().pieces());
        next.add(piece);
        replace(new Shell(next, current().board()));
        return true;
    }

    public void remove(int index) {
        var next = new ArrayList<>(current().pieces());
        next.remove(index);
        replace(new Shell(next, current().board()));
    }

    public void replace(Shell shell) {
        replace(new Build(shell, tuning()));
    }

    private void replace(Build next) {
        if (next.equals(current)) return;
        if (undo.size() == HISTORY) undo.removeFirst();
        undo.addLast(current);
        redo.clear();
        show(next);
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

    private void show(Build build) {
        current = build;
        issues = build.body().conflicts();
    }

    public static Shell cat() { return cat(Tuning.Board.SHORT); }

    public static Shell cat(Tuning.Board board) {
        var pieces = new ArrayList<>(Shell.stock(board).pieces());
        pieces.addAll(List.of(new Piece(Part.CURVE_SHELL, 2, 1, 1, 0),
                new Piece(Part.SLOPE, 1, 6, 4, 1), new Piece(Part.SLOPE, 5, 6, 4, 3)));
        return new Shell(pieces, board).checked();
    }
}
