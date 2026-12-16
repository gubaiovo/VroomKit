package VroomKit.garage;

import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.CourseBook.Problem;
import VroomKit.challenge.Footprint;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Advice only. The original target, authority and space checks still apply on confirmation. */
final class SiteSpace {
    private SiteSpace() {}

    static Check obstacle(ServerLevel level, BlockPos cell, Problem fallback) {
        var issue = level.getBlockState(cell).hasBlockEntity() && level.getBlockEntity(cell) instanceof Container
                ? Problem.CONTAINER : fallback;
        return new Check(issue, cell.immutable());
    }

    static Check occupant(ServerPlayer player, Entity entity) {
        var issue = entity == player ? Problem.SELF : entity instanceof LivingEntity ? Problem.CREATURE : Problem.ENTITY;
        return new Check(issue, entity.blockPosition());
    }

    static Check advise(Check issue, ServerPlayer player, BlockPos target, BlockPos origin, Footprint area) {
        if (target == null || !issue.clear() && issue.problem() != Problem.SELF) return issue;
        var level = player.level();
        double reach = player.blockInteractionRange();
        int r = (int) Math.min(6, Math.ceil(reach));
        var stand = BlockPos.betweenClosedStream(target.offset(-r, 0, -r), target.offset(r, 0, r))
                .filter(p -> !area.contains(p.getX() - origin.getX(), p.getZ() - origin.getZ()))
                .filter(p -> Vec3.atBottomCenterOf(p).add(0, player.getEyeHeight(), 0)
                        .distanceToSqr(Vec3.atCenterOf(target.below())) <= reach * reach)
                .map(BlockPos::immutable).sorted(Comparator.comparingDouble(p -> player.distanceToSqr(Vec3.atBottomCenterOf(p))))
                .filter(p -> safe(level, player, p)).findFirst().orElse(null);
        return new Check(issue.problem(), issue.pos(), stand);
    }

    private static boolean safe(ServerLevel level, ServerPlayer player, BlockPos pos) {
        if (!level.isInWorldBounds(pos.above()) || !level.getWorldBorder().isWithinBounds(pos)
                || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                || !level.isPositionEntityTicking(pos) || ToySites.reserved(level, pos)
                || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())) return false;
        var floor = level.getBlockState(pos.below());
        if (floor.hasBlockEntity() || !floor.getFluidState().isEmpty()
                || !floor.isFaceSturdy(level, pos.below(), Direction.UP)) return false;
        var box = new AABB(pos).expandTowards(0, 1, 0);
        return level.getEntities(player, box, e -> !e.isSpectator()).isEmpty() && level.noCollision(player, box);
    }
}
