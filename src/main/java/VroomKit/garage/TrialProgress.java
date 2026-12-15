package VroomKit.garage;

import VroomKit.challenge.Official;
import VroomKit.challenge.TrialStatus;
import VroomKit.challenge.TrialStatus.Hint;
import VroomKit.motion.ShortChassis;
import VroomKit.motion.ShortChassis.State;
import java.util.List;
import net.minecraft.core.BlockPos;

/** One driver's adjacent server poses. Recovery and retry never submit a sweep. */
final class TrialProgress {
    private static final double MAX_LEG = ShortChassis.MAX_SPEED / ShortChassis.TICKS_PER_SECOND + 1e-6;
    private final List<Gate> gates;
    private final BlockPos tray;
    private int passed, held, notice;
    private Hint hint = Hint.DRIVE;

    TrialProgress(CourseSite site) {
        var tiles = site.layout().tiles();
        gates = Official.C01.manifest().checkpoints().stream().map(i -> {
            var tile = tiles.get(i);
            var last = tiles.get(i - 1);
            int dx = tile.dx(last), dz = tile.dz(last);
            return new Gate(site.origin().getX() + tile.x() + .5 - dx * .5,
                    site.origin().getZ() + tile.z() + .5 - dz * .5, dx, dz);
        }).toList();
        tray = site.finish();
    }

    /** Signed distance to the entrance, clipped to the one-block line at the tick's crossing time. */
    private record Gate(double x, double z, int dx, int dz) {
        int crossing(State a, State b) {
            double start = (a.x() - x) * dx + (a.z() - z) * dz;
            double end = (b.x() - x) * dx + (b.z() - z) * dz;
            if (!(start < 0 && end >= 0 || start > 0 && end <= 0)) return 0;
            double t = start / (start - end);
            double across = (a.x() - x + t * (b.x() - a.x())) * dz - (a.z() - z + t * (b.z() - a.z())) * dx;
            if (Math.abs(across) > .5) return 0;
            return end > start && a.speed() >= 0 && b.speed() >= 0 ? 1 : -1;
        }
    }

    TrialStatus status() { return new TrialStatus(passed, held, hint); }

    void interrupt(Hint reason) {
        if (finished()) return;
        held = 0;
        hint = reason;
        notice = reason == Hint.DRIVE ? 0 : 32;
    }

    boolean finished() { return held == TrialStatus.REQUIRED; }

    void step(State before, State after, boolean driving) {
        if (finished()) return;
        if (notice > 0 && --notice == 0) hint = Hint.DRIVE;
        if (!driving || !onRoad(before) || !onRoad(after)
                || Math.hypot(after.x() - before.x(), after.z() - before.z()) > MAX_LEG) {
            held = 0;
            return;
        }
        for (int i = passed; i < gates.size(); i++) {
            int sign = gates.get(i).crossing(before, after);
            if (sign == 0) continue;
            if (sign < 0) interrupt(Hint.REVERSE);
            else if (i != passed) interrupt(Hint.ORDER);
            else {
                passed++;
                interrupt(Hint.DRIVE);
            }
            break;
        }
        if (!StopLight.contains(tray, after)) held = 0;
        else if (passed < gates.size()) interrupt(Hint.ORDER);
        else {
            hint = Hint.DRIVE;
            held++;
        }
    }

    private boolean onRoad(State state) {
        return state.grounded() && Math.abs(state.y() - tray.getY() - StopLight.TOP) < 1e-6;
    }
}
