package VroomKit.garage;

import VroomKit.VroomKitMod;
import VroomKit.motion.Chassis.State;
import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;

import static VroomKit.motion.Chassis.*;

/** Queries the existing world. Never requests a ticket, changes a block or spawns a platform. */
record DrivingSurface(ServerLevel level, List<AABB> road) {
    DrivingSurface(ServerLevel level) { this(level, List.of()); }

    DrivingSurface {
        road = List.copyOf(road);
    }

    private static final double REACH = Math.hypot(Tuning.Board.LONG.length, WIDTH) / 2 + FASTEST / TICKS_PER_SECOND + 0.01;

    private static final TagKey<Block> LOOSE = TagKey.create(Registries.BLOCK,
            Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "loose_surface"));

    /** Sample the four contact patches in already ticking chunks. At a seam, two loose wheels suffice. */
    Tires.Grip grip(State state, Tires tires) {
        if (!state.grounded()) return tires.grip(false);
        double cos = Math.cos(state.yaw()), sin = Math.sin(state.yaw());
        int loose = 0;
        for (int i = 0; i < 4; i++) {
            double along = (i & 1) == 0 ? -state.tuning().board().wheelbase / 2 : state.tuning().board().wheelbase / 2;
            double across = (i & 2) == 0 ? -HALF_TRACK : HALF_TRACK;
            var pos = BlockPos.containing(state.x() + along * cos - across * sin, state.y() - 1e-6,
                    state.z() + along * sin + across * cos);
            if (level.getBlockState(pos).is(LOOSE) && ++loose == 2) break;
        }
        return tires.grip(loose >= 2);
    }

    Lip lip(State state) {
        if (!state.grounded() || state.speed() <= CRUISE) return null;
        var pos = BlockPos.containing(state.x() - state.tuning().board().length / 2 * Math.cos(state.yaw()), state.y() - 1e-6,
                state.z() - state.tuning().board().length / 2 * Math.sin(state.yaw()));
        var block = level.getBlockState(pos);
        if (!(block.getBlock() instanceof SceneBlock part) || part.kind != ScenePiece.Kind.LID) return null;
        var dir = block.getValue(SceneBlock.FACING);
        return new Lip(pos.getX(), pos.getY(), pos.getZ(), dir.getStepX(), dir.getStepZ());
    }

    State placement(ServerPlayer player, BlockPos pos, Direction direction, Entity preview, Tuning tuning) {
        double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        if (!player.isWithinBlockInteractionRange(pos, 0) || !ready(x, z)) return fail(player, pos, "unavailable");
        if (!player.mayInteract(level, pos) || !player.mayInteract(level, pos.above())) {
            return fail(player, pos, "protected");
        }
        var support = level.getBlockState(pos);
        if (support.hasBlockEntity() || !support.getFluidState().isEmpty()) return fail(player, pos, "support");
        double top = support.getCollisionShape(level, pos).toAabbs().stream()
                .filter(b -> b.minX <= 0.5 && b.maxX >= 0.5 && b.minZ <= 0.5 && b.maxZ >= 0.5)
                .mapToDouble(b -> b.maxY).max().orElse(0);
        if (top <= 0) return fail(player, pos, "support");
        var state = State.parked(x, ToySites.top(level, pos, pos.getY() + top), z, direction.toYRot() + 90.0, tuning);
        if (!safe(player, state, preview)) return fail(player, pos, "occupied");
        return state;
    }

    private State fail(ServerPlayer player, BlockPos pos, String reason) {
        player.sendOverlayMessage(CarKit.message(reason, pos.toShortString()));
        return null;
    }

    boolean ready(double x, double z) {
        // BlockCollisions also examines oversized shapes in adjacent cells.
        double radius = REACH + 1.001;
        for (int i = Mth.floor(x - radius) >> 4; i <= Mth.floor(x + radius) >> 4; i++) {
            for (int j = Mth.floor(z - radius) >> 4; j <= Mth.floor(z + radius) >> 4; j++) {
                if (level.getChunkSource().getChunkNow(i, j) == null
                        || !level.isPositionEntityTicking(new BlockPos(i << 4, 0, j << 4))) return false;
            }
        }
        return true;
    }

    boolean visibleAhead(ServerPlayer player, State state, double distance) {
        double x = state.x() + distance * Math.cos(state.yaw());
        double z = state.z() + distance * Math.sin(state.yaw());
        var map = level.getChunkSource().chunkMap;
        return ready(x, z) && map.isChunkTracked(player, Mth.floor(x) >> 4, Mth.floor(z) >> 4)
                && level.getWorldBorder().isWithinBounds(x, z, -Math.hypot(state.tuning().board().length, WIDTH) / 2);
    }

    boolean inside(State s) {
        return level.getWorldBorder().isWithinBounds(bounds(s))
                && level.isInsideBuildHeight(Mth.floor(s.y()))
                && level.isInsideBuildHeight(Mth.floor(s.y() + s.tuning().height() - 1e-7));
    }

    boolean safe(ServerPlayer player, State s, Entity except) {
        if (!inside(s) || !ready(s.x(), s.z()) || !stable(s, nearby(s))) return false;
        var bounds = bounds(s);
        for (var cell : BlockPos.betweenClosed(BlockPos.containing(bounds.minX, s.y() - 1e-6, bounds.minZ),
                BlockPos.containing(bounds.maxX, bounds.maxY - 1e-6, bounds.maxZ))) {
            if (!player.mayInteract(level, cell) || level.getBlockState(cell).hasBlockEntity()) return false;
        }
        return !level.containsAnyLiquid(bounds) && level.getEntities(except, bounds,
                entity -> !entity.isSpectator() && (entity.isPickable() || entity instanceof Display))
                .isEmpty();
    }

    boolean canRoll(ServerPlayer player, State s, Entity car) {
        if (!safe(player, s, car)) return false;
        // A rotating rectangle sweeps the diagonal of its cross section.
        double span = Math.hypot(WIDTH, s.tuning().height());
        double dx = Math.abs(Math.sin(s.yaw())) * (span - WIDTH) / 2;
        double dz = Math.abs(Math.cos(s.yaw())) * (span - WIDTH) / 2;
        var sweep = bounds(s).inflate(dx, 0, dz).expandTowards(0, span - s.tuning().height(), 0);
        return level.getWorldBorder().isWithinBounds(sweep) && level.noCollision(car, sweep)
                && !level.containsAnyLiquid(sweep) && nearby(s).stream().noneMatch(sweep::intersects);
    }

    private static AABB bounds(State s) {
        return new AABB(s.x() - s.halfX(), s.y(), s.z() - s.halfZ(),
                s.x() + s.halfX(), s.y() + s.tuning().height(), s.z() + s.halfZ());
    }

    List<AABB> nearby(State s) {
        var query = new AABB(s.x() - REACH, s.y() - 1, s.z() - REACH,
                s.x() + REACH, s.y() + s.tuning().stepHeight() + s.tuning().height() + 0.01, s.z() + REACH);
        var boxes = new ArrayList<AABB>();
        for (var shape : level.getBlockCollisions(null, query)) {
            shape.forAllBoxes((x1, y1, z1, x2, y2, z2) -> boxes.add(new AABB(x1, y1, z1, x2, y2, z2)));
        }
        if (road.isEmpty()) ToySites.nearby(level, query, boxes);
        for (var tile : road) if (tile.intersects(query)) boxes.add(tile);
        return boxes;
    }
}
