package VroomKit.ride;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static VroomKit.control.DriveInput.*;
import static VroomKit.ride.RideMotion.*;
import static VroomKit.ride.RidePose.State.*;

/** A flat-ground kart. Steering rotates the chassis, rear tyre slip lags the travel direction. */
public final class YardKart implements RideMotion {
    private static final double RANGE = 24, LENGTH = .9, WIDTH = .62;
    private final Terrain garden;
    private final Vec3 start;
    private RidePose pose;
    private double steer, slip;
    private int blockedDirection;

    public YardKart(Vec3 anchor, double heading, Terrain garden) {
        this.garden = garden;
        start = RidePose.local(anchor, heading, 0, 0, .5);
        pose = new RidePose(start, heading, 0, 0, 0, KART);
    }

    @Override public RidePose pose() { return pose; }

    /** The selected block is the middle of the near edge of a 3 by 4 bay. */
    public static boolean fits(Vec3 anchor, double heading, Terrain yard) {
        var near = RidePose.local(anchor, heading, -1, 0, 0);
        var far = RidePose.local(anchor, heading, 1, 1.99, 3);
        if (!yard.free(new AABB(near, far).inflate(.49, 0, .49))) return false;
        for (int x = -1; x <= 1; x++) for (int z = 0; z < 4; z++) {
            if (!yard.supports(RidePose.local(anchor, heading, x, 0, z), .49)) return false;
        }
        return true;
    }

    private boolean clear(Vec3 at, double yaw) {
        double cos = Math.abs(Math.cos(Math.toRadians(yaw))), sin = Math.abs(Math.sin(Math.toRadians(yaw)));
        double x = WIDTH * cos + LENGTH * sin, z = WIDTH * sin + LENGTH * cos;
        if (!garden.supports(at, .57)) return false;
        if (garden.free(body(at, x, z))) return true;

        // A single axis-aligned envelope snags an empty corner when turning past a trunk.
        // Retest the nine smaller rotated sections only when the broad envelope overlaps.
        for (int row = -1; row <= 1; row++) for (int col = -1; col <= 1; col++) {
            var section = RidePose.local(at, yaw, col * WIDTH * 2 / 3, 0, row * LENGTH * 2 / 3);
            if (!garden.free(body(section, x / 3, z / 3))) return false;
        }
        return true;
    }

    private static AABB body(Vec3 at, double x, double z) {
        return new AABB(at.x - x, at.y, at.z - z, at.x + x, at.y + 1.99, at.z + z);
    }

    @Override public void tick(int keys) {
        boolean brake = (keys & BRAKE) != 0;
        int throttle = brake ? 0 : axis(keys, FORWARD, REVERSE);
        if (blockedDirection != 0) {
            if (throttle == blockedDirection) return;
            blockedDirection = 0;
            if (throttle == 0) return;
        }
        if (throttle == 0 && pose.speed() == 0 && (pose.state() == IMPACT || pose.state() == REAR
                || pose.state() == EDGE)) return;
        double target = throttle > 0 ? .185 : throttle * .086;
        double speed = approach(pose.speed(), target, brake ? .038 : throttle == 0 ? .0065 : .012);
        steer = approach(steer, axis(keys, RIGHT, LEFT), .27);
        boolean drift = !brake && (keys & FAST) != 0 && speed > .092 && Math.abs(steer) > .35;
        double turn = steer * speed * (drift ? 34 : 26);
        double yaw = pose.yaw() + turn;
        slip = approach(slip, drift ? turn * 2.8 : 0, drift ? 2.6 : 3.8);
        var next = RidePose.local(pose.at(), yaw - slip, 0, 0, speed);
        double distance = next.distanceToSqr(start);
        if (distance > RANGE * RANGE || !clear(next, yaw)) {
            steer = slip = 0;
            blockedDirection = speed < 0 ? -1 : 1;
            var reason = distance > RANGE * RANGE ? EDGE : blockedDirection > 0 ? IMPACT : REAR;
            pose = new RidePose(pose.at(), pose.yaw(), 0, 0, 0, reason);
            return;
        }
        blockedDirection = 0;
        var state = distance > 21 * 21 ? LIMIT : drift ? DRIFT : KART;
        pose = new RidePose(next, yaw, 0, -turn * .32, speed, state);
    }
}
