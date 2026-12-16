package VroomKit.motion;

import net.minecraft.world.phys.AABB;

import static VroomKit.motion.Chassis.*;

/** A horizontal, oriented footprint. Y is clipped separately against the same block boxes. */
record Footprint(double cos, double sin, double length) {
    static Footprint at(double yaw) {
        return at(yaw, Tuning.Board.SHORT);
    }

    static Footprint at(double yaw, Tuning.Board board) {
        return new Footprint(Math.cos(yaw), Math.sin(yaw), board.length);
    }

    double halfX() {
        return (Math.abs(cos) * length + Math.abs(sin) * WIDTH) / 2;
    }

    double halfZ() {
        return (Math.abs(sin) * length + Math.abs(cos) * WIDTH) / 2;
    }

    boolean overlaps(double x, double z, AABB box) {
        double dx = x - (box.minX + box.maxX) / 2;
        double dz = z - (box.minZ + box.maxZ) / 2;
        double w = (box.maxX - box.minX) / 2;
        double d = (box.maxZ - box.minZ) / 2;
        return Math.abs(dx) < w + halfX() - EPS && Math.abs(dz) < d + halfZ() - EPS
                && Math.abs(dx * cos + dz * sin) < length / 2 + w * Math.abs(cos) + d * Math.abs(sin) - EPS
                && Math.abs(dz * cos - dx * sin) < WIDTH / 2 + w * Math.abs(sin) + d * Math.abs(cos) - EPS;
    }

    record Hit(double fraction, double normalX, double normalZ, double top) {}

    // Intersect the four time intervals during which the projected rectangles overlap.
    // Checking just the destination would miss a glancing pass across a thin corner.
    Hit sweep(double x, double z, double dx, double dz, AABB box) {
        double rx = x - (box.minX + box.maxX) / 2;
        double rz = z - (box.minZ + box.maxZ) / 2;
        double w = (box.maxX - box.minX) / 2;
        double d = (box.maxZ - box.minZ) / 2;
        var window = new Window();
        if (!window.clip(rx, dx, w + halfX(), 1, 0)
                || !window.clip(rz, dz, d + halfZ(), 0, 1)
                || !window.clip(rx * cos + rz * sin, dx * cos + dz * sin,
                        length / 2 + w * Math.abs(cos) + d * Math.abs(sin), cos, sin)
                || !window.clip(rz * cos - rx * sin, dz * cos - dx * sin,
                        WIDTH / 2 + w * Math.abs(sin) + d * Math.abs(cos), -sin, cos)) return null;
        return new Hit(Math.max(0, window.enter), window.nx, window.nz, box.maxY);
    }

    private static final class Window {
        double enter = Double.NEGATIVE_INFINITY;
        double exit = 1;
        double nx, nz;

        boolean clip(double distance, double velocity, double limit, double ax, double az) {
            if (Math.abs(velocity) < EPS) return Math.abs(distance) < limit - EPS;
            double side = -Math.signum(velocity);
            double near = (side * limit - distance) / velocity;
            double far = (-side * limit - distance) / velocity;
            if (near > enter) {
                enter = near;
                nx = side * ax;
                nz = side * az;
            }
            exit = Math.min(exit, far);
            return exit > Math.max(enter, 0) + EPS;
        }
    }
}
