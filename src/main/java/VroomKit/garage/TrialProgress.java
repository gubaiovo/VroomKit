package VroomKit.garage;

import VroomKit.challenge.Discovery;
import VroomKit.challenge.TrialStatus;
import VroomKit.challenge.TrialStatus.Alignment;
import VroomKit.challenge.TrialStatus.Finding;
import VroomKit.challenge.TrialStatus.Hint;
import VroomKit.motion.Chassis;
import VroomKit.motion.Chassis.State;
import java.util.List;
import net.minecraft.core.BlockPos;

/** One driver's adjacent server poses. Recovery and retry never submit a sweep. */
final class TrialProgress {
    private final double maxLeg;
    private final List<Gate> gates;
    private final BlockPos tray;
    private final Gate ripple;
    private final BlockPos vane;
    private final Finding entitlement;
    private Discovery found;
    private Alignment alignment = Alignment.NONE;
    private int assistTicks, cooldown;
    private int passed, held, notice;
    private Hint hint = Hint.DRIVE;

    TrialProgress(CourseSite site) {
        this(site, Finding.FIRST);
    }

    TrialProgress(CourseSite site, Finding entitlement) {
        this.entitlement = entitlement;
        var tiles = site.layout().tiles();
        maxLeg = site.car().tuning().drive().speed / Chassis.TICKS_PER_SECOND + 1e-6;
        gates = site.stage().manifest().checkpoints().stream().map(i -> {
            var tile = tiles.get(i);
            var last = tiles.get(i - 1);
            int dx = tile.dx(last), dz = tile.dz(last);
            return new Gate(site.origin().getX() + tile.x() + .5 - dx * .5,
                    site.origin().getZ() + tile.z() + .5 - dz * .5, dx, dz,
                    site.origin().getY() + tile.low() + StopLight.TOP, last.fromHalf() > last.toHalf());
        }).toList();
        tray = site.finish();
        var prize = Discovery.forStage(site.stage().manifest().id());
        if (prize == Discovery.RIPPLE) {
            var tile = tiles.get(prize.tile);
            var last = tiles.get(prize.tile - 1);
            ripple = new Gate(site.origin().getX() + tile.x() + .5, site.origin().getZ() + tile.z() + .5,
                    tile.dx(last), tile.dz(last), site.origin().getY() + tile.low() + StopLight.TOP, false);
        } else ripple = null;
        if (prize == Discovery.VANE) {
            var tile = tiles.get(prize.tile);
            vane = site.origin().offset(tile.x(), 0, tile.z());
        } else vane = null;
    }

    /** Signed distance to the entrance, clipped to the one-block line at the tick's crossing time. */
    private record Gate(double x, double z, int dx, int dz, double height, boolean downhill) {
        private boolean supported(State state) {
            // On a downhill exit the rear axle can still be riding the approach ramp.
            double above = state.y() - height;
            return above >= -1e-6 && above <= (downhill ? .5 : 0) + 1e-6;
        }

        int crossing(State a, State b, double width) {
            // A car passing underneath the bridge never crosses its checkpoint.
            if (!supported(a) || !supported(b)) return 0;
            double start = (a.x() - x) * dx + (a.z() - z) * dz;
            double end = (b.x() - x) * dx + (b.z() - z) * dz;
            if (!(start < 0 && end >= 0 || start > 0 && end <= 0)) return 0;
            double t = start / (start - end);
            double across = (a.x() - x + t * (b.x() - a.x())) * dz - (a.z() - z + t * (b.z() - a.z())) * dx;
            if (Math.abs(across) > width + 1e-9) return 0;
            return end > start && a.speed() >= 0 && b.speed() >= 0 ? 1 : -1;
        }
    }

    TrialStatus status() {
        return new TrialStatus(passed, held, hint, alignment, found == null ? Finding.NONE : entitlement);
    }
    Discovery found() { return found; }

    TrialProgress retry(CourseSite site) {
        var fresh = new TrialProgress(site, entitlement);
        if (found != null || alignment != Alignment.NONE) fresh.advise(Alignment.RETRY, 70);
        return fresh;
    }

    private void advise(Alignment next, int ticks) {
        alignment = next;
        assistTicks = ticks;
        cooldown = 0;
    }

    /** Only show parking help after the driver has tried the horn near the gatehouse. */
    private Alignment position(State state) {
        double x = vane.getX() + .5 - state.x(), z = vane.getZ() + .5 - state.z();
        if (Math.abs(x) > 1.5 || Math.abs(z) > 1.5) return Alignment.NONE;
        if (!StopLight.supported(vane, state)) return Alignment.LAND;
        // Resolve the overhanging edge in the driver's axes, even when backing into the tile.
        if (StopLight.fits(x, state.halfX())) x = 0;
        if (StopLight.fits(z, state.halfZ())) z = 0;
        if (x == 0 && z == 0) return StopLight.contains(vane, state) ? Alignment.HONK : Alignment.STOP;
        double forward = x * Math.cos(state.yaw()) + z * Math.sin(state.yaw());
        double right = z * Math.cos(state.yaw()) - x * Math.sin(state.yaw());
        if (Math.abs(right) > Math.abs(forward)) return right > 0 ? Alignment.RIGHT : Alignment.LEFT;
        return forward > 0 ? Alignment.FORWARD : Alignment.BACK;
    }

    void horn(State state) {
        if (finished() || vane == null || found != null) return;
        if (StopLight.contains(vane, state)) {
            found = Discovery.VANE;
            advise(Alignment.NONE, 0);
        } else {
            var next = position(state);
            if (next != Alignment.NONE) advise(next, 90);
        }
    }

    void waitForHorn(State state, int ticks) {
        if (vane != null && found == null && position(state) != Alignment.NONE) {
            advise(Alignment.WAIT, 90);
            cooldown = ticks;
        }
    }

    private void updateAdvice(State state) {
        if (assistTicks == 0) return;
        if (--assistTicks == 0) alignment = Alignment.NONE;
        else if (alignment != Alignment.RETRY && (cooldown == 0 || --cooldown == 0)) {
            alignment = position(state);
            if (alignment == Alignment.NONE) assistTicks = 0;
        }
    }

    void interrupt(Hint reason) {
        if (finished()) return;
        held = 0;
        hint = reason;
        notice = reason == Hint.DRIVE ? 0 : 32;
    }

    boolean finished() { return held == TrialStatus.REQUIRED; }

    void step(State before, State after, boolean driving) {
        if (finished()) return;
        updateAdvice(after);
        if (notice > 0 && --notice == 0) hint = Hint.DRIVE;
        if (!driving || !before.grounded() || !after.grounded()
                || Math.hypot(after.x() - before.x(), after.z() - before.z()) > maxLeg) {
            held = 0;
            return;
        }
        if (ripple != null && ripple.crossing(before, after, .18) == 1
                && Math.cos(after.yaw()) * ripple.dx + Math.sin(after.yaw()) * ripple.dz > 0) {
            found = Discovery.RIPPLE;
            advise(Alignment.NONE, 0);
        }
        for (int i = passed; i < gates.size(); i++) {
            int sign = gates.get(i).crossing(before, after, .5);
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
}
