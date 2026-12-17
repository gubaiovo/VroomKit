package VroomKit.ride;

import net.minecraft.world.phys.Vec3;

import static VroomKit.control.DriveInput.*;
import static VroomKit.ride.RideMotion.*;
import static VroomKit.ride.RidePose.State.*;

/** A yard glider with a short takeoff run, banked turns and a shallow unpowered glide. */
public final class PaperPlane implements RideMotion {
    public static final double RANGE = 24, CEILING_HEIGHT = 12;
    private static final double LIFTOFF = .158;
    private final Vec3 anchor;
    private final Terrain yard;
    private RidePose pose;
    private double speed, pitch, bank;
    private boolean airborne, landed;

    public PaperPlane(Vec3 anchor, double heading, Terrain yard) {
        this.anchor = anchor;
        this.yard = yard;
        pose = new RidePose(RidePose.local(anchor, heading, 0, 0, .5), heading, 0, 0, 0, TAXI);
    }

    @Override public RidePose pose() { return pose; }

    private void stop(RidePose.State reason) {
        speed = 0;
        pose = new RidePose(pose.at(), pose.yaw(), pitch, bank, 0, reason);
    }

    @Override public void tick(int keys) {
        if (pose.state() == BLOCKED || pose.state() == EDGE) return;
        int turn = axis(keys, RIGHT, LEFT);
        boolean assisted = (keys & AUTO_CRUISE) != 0;
        boolean cruise = assisted && airborne;
        boolean power = cruise || (keys & FORWARD) != 0;
        boolean down = (keys & (cruise ? FLY_DOWN : REVERSE)) != 0;
        boolean up = !down && (keys & BRAKE) != 0;
        if (!airborne) {
            speed = approach(speed, down || !power ? 0 : .222, down ? .026 : power ? .012 : .006);
            if (speed >= LIFTOFF && power && up) {
                airborne = true;
                landed = false;
            }
        } else {
            speed = approach(speed, down ? .132 : power ? .245 : .151, .006);
        }
        bank = approach(bank, airborne ? 24 * turn : 0, 3);
        double yaw = pose.yaw() + (airborne ? bank * .175 : turn * Math.min(3.6, speed * 45));
        double desired = down ? -20 : up && power ? 26 : power ? 0 : -11;
        boolean ceiling = pose.at().y >= anchor.y + CEILING_HEIGHT - .55 && desired > 0;
        pitch = approach(pitch, airborne && !ceiling ? desired : 0, 3.25);
        double dy = speed * Math.sin(Math.toRadians(pitch));
        double ahead = speed * Math.cos(Math.toRadians(pitch));
        var next = RidePose.local(pose.at(), yaw, 0, dy, ahead);
        if (next.y > anchor.y + CEILING_HEIGHT) next = new Vec3(next.x, anchor.y + CEILING_HEIGHT, next.z);
        double radius = next.subtract(anchor).horizontalDistance();
        if (radius > RANGE || next.y < anchor.y - 4) {
            stop(EDGE);
            return;
        }
        if (airborne && dy < 0 && Math.floor(next.y) < Math.floor(pose.at().y)) {
            var surface = new Vec3(next.x, Math.floor(pose.at().y), next.z);
            if (yard.supports(surface, .27)) {
                next = surface;
                pitch = bank = 0;
                airborne = false;
                landed = true;
            }
        }
        // Include both wingtips and the pilot. Do not move through a tree, untracked chunk or low ceiling.
        if (!yard.free(bounds(next, .78, .76)) || !airborne && !yard.supports(next, .27)) {
            stop(BLOCKED);
            return;
        }
        var state = !airborne ? landed ? LANDED : TAXI : ceiling ? CEILING
                : pitch > 2 ? LIFT : pitch < -2 ? DESCEND : FLY;
        if (radius >= RANGE - 6 && !(assisted && landed)) state = LIMIT;
        pose = new RidePose(next, yaw, pitch, bank, speed, state);
    }
}
