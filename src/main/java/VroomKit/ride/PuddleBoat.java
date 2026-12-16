package VroomKit.ride;

import java.util.function.Predicate;
import net.minecraft.world.phys.Vec3;

import static VroomKit.control.DriveInput.*;
import static VroomKit.ride.RideMotion.*;
import static VroomKit.ride.RidePose.State.*;

/** A shallow hull on the same water surface as the launch. No stepping up banks or down waterfalls. */
public final class PuddleBoat implements RideMotion {
    private static final double RANGE = 24;
    private final Predicate<Vec3> water;
    private final Vec3 origin;
    private Vec3 point;
    private RidePose pose;
    private double yaw, speed, helm;
    private int ticks;

    public PuddleBoat(Vec3 anchor, double heading, Predicate<Vec3> water) {
        this.water = water;
        origin = point = anchor;
        yaw = heading;
        pose = new RidePose(point.add(0, -.111, 0), yaw, 0, 0, 0, FLOAT);
    }

    @Override public RidePose pose() { return pose; }

    @Override public void tick(int keys) {
        int throttle = axis(keys, FORWARD, REVERSE);
        boolean braking = (keys & BRAKE) != 0;
        helm = approach(helm, axis(keys, RIGHT, LEFT), .21);
        yaw += helm * (1.9 + Math.min(3, Math.abs(speed) * 18)) * (speed < -.004 ? -1 : 1);
        double target = throttle > 0 ? ((keys & FAST) != 0 ? .21 : .158) : .089 * throttle;
        speed = approach(speed, braking ? 0 : target, braking ? .029 : throttle == 0 ? .0031 : .009);
        var ahead = RidePose.local(point, yaw, 0, 0, Math.copySign(1.1, speed));
        boolean bank = !water.test(ahead);
        if (bank) speed = Math.clamp(speed, -.049, .055);
        var next = RidePose.local(point, yaw, 0, 0, speed);
        var state = bank ? BANK : FLOAT;
        if (!water.test(point) || !water.test(next)) {
            speed = 0;
            state = BEACHED;
        } else if (next.distanceToSqr(origin) > RANGE * RANGE) {
            speed = 0;
            state = LIMIT;
        } else {
            point = next;
            if (point.distanceToSqr(origin) >= (RANGE - 3) * (RANGE - 3)) state = LIMIT;
        }
        double wave = ++ticks * .16;
        double bob = Math.sin(wave) * .013;
        pose = new RidePose(point.add(0, -.111 + bob, 0), yaw, speed * 14 + Math.cos(wave),
                -helm * speed * 31 + Math.sin(wave * .59), speed, state);
    }
}
