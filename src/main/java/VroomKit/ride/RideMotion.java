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

    /** The selected block is the middle of the near edge of a 3 by 4 bay. */
    static boolean bay(Vec3 anchor, double heading, Terrain yard) {
        var near = RidePose.local(anchor, heading, -1, 0, 0);
        var far = RidePose.local(anchor, heading, 1, 1.99, 3);
        if (!yard.free(new AABB(near, far).inflate(.49, 0, .49))) return false;
        for (int x = -1; x <= 1; x++) for (int z = 0; z < 4; z++) {
            if (!yard.supports(RidePose.local(anchor, heading, x, 0, z), .49)) return false;
        }
        return true;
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
