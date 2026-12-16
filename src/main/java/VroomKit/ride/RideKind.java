package VroomKit.ride;

import net.minecraft.world.phys.Vec3;

public enum RideKind {
    LOOP("loop_racer", .25, .19),
    BOAT("puddle_boat", .25, .238),
    PLANE("paper_plane", .25, .241),
    KART("yard_kart", 1, .61);

    public final String id;
    public final double scale;
    private final double bench;

    RideKind(String id, double scale, double bench) {
        this.id = id;
        this.scale = scale;
        this.bench = bench;
    }

    public Vec3 seat(RidePose pose) {
        return pose.offset(0, bench, -.045);
    }
}
