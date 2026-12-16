package VroomKit.ride;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One fixed server tick per sample, regardless of packet rate or frame rate. */
public interface RideMotion {
    interface Terrain {
        boolean free(AABB box);
        boolean supports(Vec3 point, double radius);
    }

    static AABB bounds(Vec3 sole, double radius, double height) {
        return new AABB(sole.x - radius, sole.y, sole.z - radius,
                sole.x + radius, sole.y + height, sole.z + radius);
    }

    RidePose pose();
    void tick(int keys);

    static double approach(double from, double to, double amount) {
        return from + Math.clamp(to - from, -amount, amount);
    }

    static int axis(int keys, int positive, int negative) {
        return ((keys & positive) != 0 ? 1 : 0) - ((keys & negative) != 0 ? 1 : 0);
    }
}
