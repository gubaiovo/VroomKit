package VroomKit.client;

import VroomKit.motion.Chassis;
import org.joml.Vector3f;

/** Angles for the preview only. The plan and the part being placed never rotate with the camera. */
record WorkshopCamera(float yaw, float pitch, float zoom) {
    static final WorkshopCamera HOME = new WorkshopCamera(32, 28, 1);

    static final WorkshopCamera PLAN = new WorkshopCamera(0, 90, 1);

    float scale(int height) { return scale(height, Chassis.LENGTH, Chassis.HEIGHT); }

    float scale(int height, CarMesh body) {
        return scale(height, body.board.length, Chassis.HEIGHT + body.suspension.lift);
    }

    private float scale(int height, double length, double rise) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        double depth = length * Math.abs(Math.sin(y)) + Chassis.WIDTH * Math.abs(Math.cos(y));
        double extent = rise * Math.cos(p) + depth * Math.sin(p);
        return (float) Math.min(175 / length, (height - 4) / extent) * zoom;
    }

    /** Invert the orthographic turntable transform. Chassis and wheels occlude, but cannot be removed. */
    int pick(CarMesh body, CarMesh wheel, double dx, double dy, int height) {
        float scale = scale(height, body);
        float x = (float) Math.toRadians(-pitch), y = (float) Math.toRadians(yaw);
        var origin = new Vector3f((float) dx / scale, (float) -dy / scale, 1).rotateX(x).rotateY(y);
        var direction = new Vector3f(0, 0, -1).rotateX(x).rotateY(y);
        var hit = body.cast(origin, direction);
        int part = body.pieceAt(hit.face());
        if (part < 0) return -1;
        for (int axle = -1; axle <= 1; axle += 2) {
            for (int side = -1; side <= 1; side += 2) {
                var local = new Vector3f(origin).sub(body.wheelX(axle), body.wheelY(), (float) (side * Chassis.HALF_TRACK));
                if (wheel.cast(local, direction).distance() < hit.distance()) return -1;
            }
        }
        return part;
    }

    WorkshopCamera drag(double dx, double dy) {
        // The model is drawn with -yaw. Move its near face with the pointer.
        float nextYaw = (float) ((yaw - dx * .85) % 360);
        float nextPitch = Math.clamp((float) (pitch + dy * .55), 8, 90);
        return new WorkshopCamera(nextYaw, nextPitch, zoom);
    }

    WorkshopCamera scroll(double steps) {
        return new WorkshopCamera(yaw, pitch, Math.clamp((float) (zoom + steps * .1), .65f, 1.45f));
    }
}
