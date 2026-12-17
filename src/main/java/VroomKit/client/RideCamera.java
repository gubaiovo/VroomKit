package VroomKit.client;

import VroomKit.ride.RideKind;
import VroomKit.ride.RidePose;
import VroomKit.ride.RideStatus;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/** Clip immediately on approach. Extend gradually along the current, already checked sight line. */
final class RideCamera {
    private long last;
    private double fraction = 1;
    private boolean close;
    private Vec3 target, clipped;

    void reset() {
        last = 0;
        fraction = 1;
        close = false;
    }

    boolean close() { return close; }
    Vec3 target() { return target; }
    Vec3 clipped() { return clipped; }

    double distance(RideKind kind, double desired, double clear, long now) {
        if (desired <= 1e-6) return 0;
        double dt = Math.clamp((now - last) * 1e-9, 0, .05);
        last = now;
        double current = fraction * desired;
        double allowed = Math.clamp(clear, 0, desired);
        double lift = Math.min(2.8 * dt, (allowed - current) * (1 - Math.exp(-10 * dt)));
        double result = Math.min(allowed, current + Math.max(0, lift));
        if (allowed - result < .001) result = allowed;
        fraction = result / desired;
        // Only the kart has a full-size driver. Its head covers the road well before the lens reaches the seat.
        double threshold = kind == RideKind.KART ? (close ? .92 : .82) : (close ? .55 : .40);
        close = fraction < threshold;
        return result;
    }

    DriveCamera.Pose view(LocalPlayer player, RideStatus ride, RidePose pose, boolean onboard, long now) {
        var pivot = ride.kind().seat(pose);
        var aim = desired(ride, pose, pivot, onboard);
        target = aim.position();
        clipped = DriveCamera.clipped(player, pivot, target);
        double length = pivot.distanceTo(target);
        double safe = distance(ride.kind(), length, pivot.distanceTo(clipped), now);
        var eye = length <= 1e-6 ? pivot : pivot.lerp(target, safe / length);
        return new DriveCamera.Pose(eye, aim.yaw(), aim.pitch());
    }

    static DriveCamera.Pose desired(RideStatus ride, RidePose p, Vec3 pivot, boolean onboard) {
        if (onboard) {
            boolean kart = ride.kind() == RideKind.KART;
            var eye = kart ? p.offset(0, 1.345, -.235) : p.offset(0, .462, .085);
            return new DriveCamera.Pose(eye, (float) p.yaw(), (kart ? 17 : 8) - (float) p.pitch());
        }
        return switch (ride.kind()) {
            case KART -> new DriveCamera.Pose(RidePose.local(pivot, p.yaw(), .56, 2.05, -3.65),
                    (float) p.yaw() + 8, 19);
            case PLANE -> new DriveCamera.Pose(RidePose.local(pivot, p.yaw(), 0, 1.05, -3.04),
                    (float) p.yaw(), 9);
            case BOAT -> new DriveCamera.Pose(RidePose.local(pivot, p.yaw(), .32, 1.02, -2.25),
                    (float) p.yaw() + 7, 15);
            case LOOP -> {
                double rise = 1.18 - .43 * (pivot.y - ride.anchor().y() - .29);
                var eye = RidePose.local(pivot, ride.heading(), 1.78, rise, -2.65);
                float pitch = (float) Math.toDegrees(Math.atan2(rise, 3.19)) - 10;
                yield new DriveCamera.Pose(eye, ride.heading() + 32, pitch);
            }
        };
    }
}
