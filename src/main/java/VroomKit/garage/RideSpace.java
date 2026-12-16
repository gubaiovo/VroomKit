package VroomKit.garage;

import VroomKit.ride.LoopTrack;
import VroomKit.ride.RidePose;
import VroomKit.ride.RideMotion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** All terrain probes are read-only. Check neighbors before asking for large collision shapes. */
record RideSpace(ServerPlayer player) implements RideMotion.Terrain {
    @Override public boolean free(AABB box) {
        if (!clear(player, box)) return false;
        var level = player.level();
        for (var pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            if (hazardous(level, pos) || ToySites.reserved(level, pos) || !level.isPositionEntityTicking(pos)
                    || !level.getChunkSource().chunkMap.isChunkTracked(player, pos.getX() >> 4, pos.getZ() >> 4)) return false;
        }
        return true;
    }

    @Override public boolean supports(Vec3 point, double radius) {
        var box = RideMotion.bounds(point, radius, .1);
        if (point.y != Math.floor(point.y) || !loaded(player.level(), box)) return false;
        for (var pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, point.y - 1, box.minZ),
                BlockPos.containing(box.maxX, point.y - 1, box.maxZ))) {
            if (!ground(player, pos)) return false;
        }
        return true;
    }

    static boolean loaded(ServerLevel level, AABB box) {
        if (!level.isInsideBuildHeight(Mth.floor(box.minY) - 1)
                || !level.isInsideBuildHeight(Mth.floor(box.maxY))
                || !level.getWorldBorder().isWithinBounds(box)) return false;
        for (int x = Mth.floor(box.minX - 1) >> 4; x <= Mth.floor(box.maxX + 1) >> 4; x++) {
            for (int z = Mth.floor(box.minZ - 1) >> 4; z <= Mth.floor(box.maxZ + 1) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    static boolean clear(ServerPlayer player, AABB box) {
        var level = player.level();
        return loaded(level, box) && level.noCollision(player, box) && !level.containsAnyLiquid(box)
                && level.getEntities(player, box, e -> e.isAlive() && !e.isSpectator()
                && e != player.getVehicle() && e.isPickable()).isEmpty();
    }

    static boolean hazardous(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.is(BlockTags.FIRE) || state.is(BlockTags.PORTALS) || state.is(Blocks.CACTUS)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)
                || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.POINTED_DRIPSTONE);
    }

    static boolean ground(ServerPlayer player, BlockPos pos) {
        var level = player.level();
        var state = level.getBlockState(pos);
        return player.mayInteract(level, pos) && !state.hasBlockEntity() && !hazardous(level, pos)
                && state.getFluidState().isEmpty() && state.isFaceSturdy(level, pos, Direction.UP);
    }

    static boolean water(ServerPlayer player, Vec3 point) {
        var level = player.level();
        var hull = AABB.ofSize(point.add(0, .37, 0), .94, .74, .94);
        if (!new RideSpace(player).free(hull)) return false;
        var low = BlockPos.containing(point.x - .28, point.y - .01, point.z - .28);
        var high = BlockPos.containing(point.x + .28, point.y - .01, point.z + .28);
        for (var pos : BlockPos.betweenClosed(low, high)) {
            if (!level.getBlockState(pos).is(Blocks.WATER) || !level.getFluidState(pos).isSource()
                    || !player.mayInteract(level, pos)) return false;
        }
        return true;
    }

    static boolean rails(ServerPlayer player, Vec3 anchor, double heading) {
        var other = RidePose.local(anchor, heading, -1, 4.85, LoopTrack.LENGTH - 1);
        var room = new AABB(anchor, other).inflate(.49, 0, .49);
        if (!new RideSpace(player).free(room)) return false;
        for (var pos : BlockPos.betweenClosed(BlockPos.containing(anchor), BlockPos.containing(other.x, anchor.y, other.z))) {
            if (!ground(player, pos.below())) return false;
        }
        return true;
    }
}
