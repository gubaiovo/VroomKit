package VroomKit.motion;

import VroomKit.motion.Chassis.State;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.function.Predicate;

/** Per-outing history, newest first. Positions come only from validated world ticks. */
public final class RecoveryTrail {
    private static final int CAPACITY = 96;
    private static final double SPACING = 0.25;
    private final ArrayDeque<State> points = new ArrayDeque<>();

    public void remember(State state) {
        if (!state.grounded()) throw new IllegalArgumentException("An airborne pose is not a checkpoint");
        var last = points.peekFirst();
        if (last != null && close(state, last, SPACING)) return;
        points.addFirst(stopped(state));
        if (points.size() > CAPACITY) points.removeLast();
    }

    public Optional<State> latest() {
        return Optional.ofNullable(points.peekFirst());
    }

    public Optional<State> recover(State current, boolean overturned, Predicate<State> valid) {
        if (overturned && valid.test(current)) return Optional.of(stopped(current));
        State chosen = null;
        for (var point : points) {
            // For a stuck upright car prefer some space to turn, with the latest safe point as fallback.
            if (!valid.test(point)) continue;
            if (chosen == null) chosen = point;
            if (overturned || !close(current, point, current.tuning().board().length)) {
                chosen = point;
                break;
            }
        }
        if (chosen == null) return Optional.empty();
        // A second recovery must never take the driver forward along a discarded part of the route.
        while (points.getFirst() != chosen) points.removeFirst();
        return Optional.of(chosen);
    }

    private static boolean close(State a, State b, double threshold) {
        return Math.abs(a.y() - b.y()) < 1e-6 && Math.hypot(a.x() - b.x(), a.z() - b.z()) < threshold;
    }

    public static State stopped(State state) {
        return new State(state.x(), state.y(), state.z(), state.yaw(), 0, 0, true, state.tuning());
    }
}
