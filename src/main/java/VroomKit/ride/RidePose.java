package VroomKit.ride;

import net.minecraft.world.phys.Vec3;

/** Contact point in the world, Minecraft yaw, nose-up pitch and right bank in degrees. */
public record RidePose(Vec3 at, double yaw, double pitch, double bank, double speed, State state) {
    public enum State {
        READY, GUIDED, LOOP, JUMP, CAUGHT, MISSED, FINISH,
        FLOAT, BANK, BEACHED, LIMIT,
        TAXI, LIFT, FLY, DESCEND, LANDED, CEILING, EDGE, BLOCKED,
        KART, DRIFT, IMPACT, REAR
    }

    public Vec3 offset(double left, double up, double ahead) {
        var p = new Vec3(left, up, ahead).zRot((float) -Math.toRadians(bank)).xRot((float) Math.toRadians(pitch));
        return local(at, yaw, p.x, p.y, p.z);
    }

    public static Vec3 local(Vec3 origin, double yaw, double left, double up, double ahead) {
        double angle = Math.toRadians(yaw), c = Math.cos(angle), s = Math.sin(angle);
        return origin.add(c * left - s * ahead, up, s * left + c * ahead);
    }

    public RidePose between(RidePose next, float t) {
        if (at.distanceToSqr(next.at) > 4) return next;
        return new RidePose(at.lerp(next.at, t), angle(yaw, next.yaw, t),
                angle(pitch, next.pitch, t), angle(bank, next.bank, t), next.speed, next.state);
    }

    private static double angle(double a, double b, float t) {
        return a + Math.IEEEremainder(b - a, 360) * t;
    }
}
