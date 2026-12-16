package VroomKit.client;

import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.workshop.Assembly;
import VroomKit.workshop.Draft;
import VroomKit.workshop.Shell;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;


/** Slot choices share a single draft. Switching boards is a two-step, reversible edit. */
final class WorkshopSetup {
    record Option(String item, int left, int top, int width, Tuning tuning) {
        boolean hit(int x, int y) {
            return x >= left && x < left + width && y >= top && y < top + 24;
        }
    }

    record Review(Assembly next, Map<Integer, Shell.Conflict> removed, boolean restoring) {}

    private final Draft draft;
    private List<Option> options;
    private Tuning shown;
    private Review review;

    WorkshopSetup(Draft draft) { this.draft = draft; }

    boolean activePage(String key) {
        boolean decision = key.equals("cancel_swap") || key.equals("use_swap");
        return comparing() == decision;
    }

    Review review() { return review; }
    boolean comparing() { return review != null; }
    Shell body() { return comparing() ? review.next.body() : draft.current(); }
    Tuning tuning() { return comparing() ? review.next.tuning() : draft.tuning(); }

    List<Option> options() {
        var current = draft.tuning();
        if (current.equals(shown)) return options;
        var all = new ArrayList<Option>();
        for (var board : Tuning.Board.values()) {
            all.add(new Option(board.item(), 298 + board.ordinal() * 99, 42, 96, current.withBoard(board)));
        }
        for (var drive : Tuning.Drive.values()) {
            all.add(new Option(drive.item, 298 + drive.ordinal() * 66, 79, 63, current.withDrive(drive)));
        }
        for (var tires : Tires.values()) {
            all.add(new Option(tires.item, 298 + tires.ordinal() * 99, 116, 96, current.withTires(tires)));
        }
        for (var spring : Tuning.Spring.values()) {
            all.add(new Option(spring.item, 298 + spring.ordinal() * 99, 153, 96, current.withSpring(spring)));
        }
        shown = current;
        options = List.copyOf(all);
        return options;
    }

    Option at(int x, int y) {
        if (!comparing()) for (var option : options()) if (option.hit(x, y)) return option;
        return null;
    }

    void select(Option option) {
        if (comparing() || !options().contains(option)) return;
        var next = option.tuning();
        if (next.board() == draft.current().board()) draft.tune(next);
        else {
            var swap = draft.current().preview(next.board());
            review = new Review(new Assembly(swap.kept(), next), swap.removed(), false);
        }
    }

    void restore(Assembly previous) {
        review = new Review(previous, Map.of(), true);
    }

    void decide(boolean keep) {
        if (review == null) return;
        if (keep) draft.restore(review.next);
        review = null;
    }
}
