package VroomKit.room;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import static VroomKit.room.RoomPlan.*;

/** Sweeps a stationary, east-west scale sample against the world's block shapes. */
record RoomProbes(ServerLevel level, BlockPos origin) {
    record Result(String name, double expected, double measured) {
        boolean passed() {
            return Math.abs(measured - expected) < 1.0e-6;
        }
    }

    List<Result> measure() {
        return List.of(
                landing("floor", 2.5, 2, 10.5, 1),
                landing("under", 4.5, 2, 6.5, 1),
                landing("table", 4.5, 4.25, 6.5, 3.5),
                landing("carpet", 8.5, 2, 6.5, 1.0625),
                landing("slab", 11.5, 2.5, 6.5, 1.5),
                landing("low", 11.25, 2.5, 5.5, 1.5),
                landing("high", 11.75, 2.5, 5.5, 2),
                landing("garden", 14.5, 3, 6.5, 2),
                new Result("leg", 0.25, move(2.5, 1, 8.5, 1, 0, 0).x()),
                new Result("west", 0.50, -move(1.75, 1, 1.65, -1, 0, 0).x()),
                new Result("north", 0.50, -move(1.75, 1, 1.65, 0, 0, -1).z()),
                new Result("lip", 0.25, move(7.5, 1, 6.5, 1, 0, 0).x()),
                new Result("door", 3, move(7.5, 1.0625, 6.5, 3, 0, 0).x()));
    }

    private Result landing(String name, double x, double y, double z, double expected) {
        return new Result(name, expected, y + move(x, y, z, 0, -1.5, 0).y());
    }

    // For a free-position sample the origin is the support block, not the room.
    double surface() {
        return 1.25 + move(0.5, 1.25, 0.5, 0, -1.5, 0).y();
    }

    private Vec3 move(double x, double y, double z, double dx, double dy, double dz) {
        AABB box = new AABB(x - BODY_LENGTH / 2, y, z - BODY_WIDTH / 2,
                x + BODY_LENGTH / 2, y + BODY_HEIGHT, z + BODY_WIDTH / 2).move(origin);
        return Entity.collideBoundingBox(CollisionContext.empty(), new Vec3(dx, dy, dz), box, level, List.of());
    }
}
