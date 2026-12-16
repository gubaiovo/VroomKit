package VroomKit.ride;

import net.minecraft.world.phys.Vec3;

import static VroomKit.control.DriveInput.*;
import static VroomKit.ride.RidePose.State.*;

/** One portable rail set. The two lanes meet through a pitched loop, with no crossing at the foot. */
public final class LoopTrack implements RideMotion {
    public static final int LENGTH = 14;
    public static final double BED = .102, RADIUS = 1.78, ENTRY = 4, ARC = 2 * Math.PI * RADIUS;
    public static final double RAMP = 6.8, LIP = 8.2, RECEIVE = 9.82, STOP = 13;
    private static final double GRAVITY = .024, MAX = .22;
    private final Vec3 anchor;
    private final double heading;
    private RidePose pose;
    private double travel, speed, side, height, vertical, steer;

    public LoopTrack(Vec3 anchor, double heading) {
        this.anchor = anchor;
        this.heading = heading;
        pose = guided(0, READY);
    }

    public RidePose pose() { return pose; }

    /** Distance along the approach, circumference, then exit lane. Also used to build the two rail meshes. */
    public static RidePose sample(double distance) {
        double theta = Math.clamp((distance - ENTRY) / RADIUS, 0, Math.TAU);
        if (distance < ENTRY) return new RidePose(new Vec3(0, BED, distance), 0, 0, 0, 0, GUIDED);
        if (distance < ENTRY + ARC) {
            double lane = (theta - Math.sin(theta)) / Math.TAU;
            return new RidePose(new Vec3(-lane, BED + RADIUS * (1 - Math.cos(theta)),
                    ENTRY + RADIUS * Math.sin(theta)), 0, Math.toDegrees(theta), 0, 0, LOOP);
        }
        double s = distance - ARC;
        double u = s <= LIP + 1e-9 ? Math.max(0, (s - RAMP) / (LIP - RAMP)) : 0;
        return new RidePose(new Vec3(-1, BED + .35 * u * u, s), 0, Math.toDegrees(Math.atan(.5 * u)), 0, 0, GUIDED);
    }

    public void tick(int keys) {
        switch (pose.state()) {
            case FINISH, MISSED -> { return; }
            case JUMP -> { fly(keys); return; }
            default -> {}
        }
        boolean stop = (keys & (BRAKE | REVERSE)) != 0;
        speed = Math.clamp(speed + (stop ? -.025 : (keys & FORWARD) != 0 ? .012 : -.002), 0, MAX);
        if (pose.state() == CAUGHT) {
            travel = Math.min(STOP, travel + speed);
            if (travel >= STOP) speed = 0;
            pose = guided(travel + ARC, travel >= STOP ? FINISH : CAUGHT);
            return;
        }
        travel += speed;
        if (travel < ARC + LIP) {
            pose = guided(travel, travel == 0 ? READY : sample(travel).state());
            return;
        }
        // The lip releases the guide. Preserve the tangent speed until the next downward crossing.
        travel = LIP;
        height = .35;
        speed /= Math.sqrt(1.25);
        vertical = .5 * speed;
        pose = guided(LIP + ARC, JUMP);
    }

    private void fly(int keys) {
        steer = Math.clamp(steer + ((keys & RIGHT) != 0 ? 5 : 0) - ((keys & LEFT) != 0 ? 5 : 0), -38, 38);
        double dy = vertical - GRAVITY / 2;
        double fraction = height + dy <= 0 ? height / -dy : 1;
        side -= Math.sin(Math.toRadians(steer)) * speed * fraction;
        travel += Math.cos(Math.toRadians(steer)) * speed * fraction;
        height = Math.max(0, height + dy);
        vertical -= GRAVITY;
        if (height == 0 && accepts(travel, side, steer, vertical)) {
            pose = guided(travel + ARC, CAUGHT);
            return;
        }
        var at = RidePose.local(anchor, heading, side - 1, BED + height, travel);
        if (height == 0) speed = 0;
        pose = new RidePose(at, heading + steer, height > 0 ? Math.toDegrees(Math.atan2(vertical, speed)) : 0,
                steer * .32, speed, height > 0 ? JUMP : MISSED);
    }

    public static boolean accepts(double ahead, double lateral, double yaw, double vertical) {
        return ahead >= RECEIVE && ahead <= 11.4 && Math.abs(lateral) <= .16
                && Math.abs(Math.IEEEremainder(yaw, 360)) <= 12 && vertical < 0;
    }

    private RidePose guided(double distance, RidePose.State state) {
        var point = sample(distance);
        var p = point.at();
        return new RidePose(RidePose.local(anchor, heading, p.x, p.y, p.z), heading, point.pitch(), 0, speed, state);
    }
}
