package VroomKit.garage;

import VroomKit.challenge.CourseBook;
import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.CourseBook.Problem;
import VroomKit.challenge.Official;
import VroomKit.challenge.Track.Layout;
import VroomKit.challenge.TrackShape;
import VroomKit.workshop.Appearance;
import VroomKit.motion.Chassis.State;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/** The origin is the lowest air cell at the northwest corner, not the floor clicked by the player. */
record CourseSite(BlockPos origin, int turns, Official stage) {
    CourseSite(BlockPos origin, int turns) { this(origin, turns, Official.C01); }

    static CourseSite at(BlockPos target, int turns, Official stage) {
        return new CourseSite(target.subtract(CourseBook.anchor(stage, turns)), turns, stage);
    }

    Layout layout() { return stage.layout(turns); }
    Appearance car() { return stage.manifest().vehicle().model; }

    List<AABB> road() { return TrackShape.boxes(origin, layout().track()); }

    BlockPos finish() {
        var tray = layout().tiles().getLast();
        return origin.offset(tray.x(), 0, tray.z());
    }

    Direction heading() {
        var start = layout().tiles().getFirst();
        var next = layout().tiles().get(1);
        return Direction.getApproximateNearest(next.dx(start), 0, next.dz(start));
    }

    State launch() {
        var plate = layout().tiles().getFirst();
        return State.parked(origin.getX() + plate.x() + .5, origin.getY() + StopLight.TOP,
                origin.getZ() + plate.z() + .5, heading().toYRot() + 90.0, car().tuning());
    }

    boolean contains(State state) {
        double x = state.x() - origin.getX(), z = state.z() - origin.getZ();
        return x >= state.halfX() && x + state.halfX() <= layout().width()
                && z >= state.halfZ() && z + state.halfZ() <= layout().depth();
    }

    Check inspect(ServerPlayer player, Entity except, boolean placing) {
        var level = player.level();
        var layout = layout();
        var end = origin.offset(layout.width() - 1, layout.height() - 1, layout.depth() - 1);
        var target = origin.offset(CourseBook.anchor(stage, turns)).below();
        if (placing && !player.isWithinBlockInteractionRange(target, 0)) {
            return new Check(Problem.REACH, target);
        }
        if (!level.isInWorldBounds(origin.below())) return new Check(Problem.HEIGHT, origin.below());
        if (!level.isInWorldBounds(end)) return new Check(Problem.HEIGHT, end);

        // Check availability first. Even a support shape may look at a neighbouring block.
        for (int x = (origin.getX() - 1) >> 4; x <= (end.getX() + 1) >> 4; x++) {
            for (int z = (origin.getZ() - 1) >> 4; z <= (end.getZ() + 1) >> 4; z++) {
                var sample = new BlockPos(x << 4, origin.getY(), z << 4);
                if (level.getChunkSource().getChunkNow(x, z) == null || !level.isPositionEntityTicking(sample)) {
                    return new Check(Problem.UNLOADED, sample);
                }
            }
        }
        for (var pos : BlockPos.betweenClosed(origin.below(), end)) {
            if (!player.mayBuild() || !level.getWorldBorder().isWithinBounds(pos) || !player.mayInteract(level, pos)) {
                return new Check(Problem.PROTECTED, pos.immutable());
            }
            if (ToySites.reserved(level, pos)) return new Check(Problem.OVERLAP, pos.immutable());
            var block = level.getBlockState(pos);
            if (pos.getY() < origin.getY()) {
                if (block.hasBlockEntity() || !block.getFluidState().isEmpty()
                        || !block.isFaceSturdy(level, pos, Direction.UP)) {
                    return new Check(Problem.GROUND, pos.immutable());
                }
            } else if (!block.isAir() || !block.getFluidState().isEmpty() || block.hasBlockEntity()) {
                return new Check(Problem.OCCUPIED, pos.immutable());
            }
        }
        var box = AABB.encapsulatingFullBlocks(origin, end);
        var occupants = level.getEntities(except, box, entity -> !entity.isSpectator());
        if (!occupants.isEmpty()) return new Check(Problem.ENTITY, occupants.getFirst().blockPosition());
        return Check.CLEAR;
    }
}
