package VroomKit.challenge;

import VroomKit.challenge.SiteParts.Group;
import VroomKit.challenge.Track.Part;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Shared by the visual picker and the authoritative server. Only real blocks cut off the ray. */
public record SiteAim(Group group, int level) {
    public static final SiteAim ALL = new SiteAim(Group.ALL, 0);
    public static final SiteAim ROAD = new SiteAim(Group.ROAD, 0);
    public static final SiteAim SCENERY = new SiteAim(Group.SCENERY, 0);

    public SiteAim {
        if (level < 0 || level >= Track.HEIGHT || group != Group.LEVEL && level != 0) {
            throw new IllegalArgumentException("Invalid edit layer");
        }
    }

    public static List<SiteAim> filters(Track track) {
        var filters = new ArrayList<SiteAim>();
        filters.add(ALL);
        if (!track.props().isEmpty()) {
            filters.add(ROAD);
            filters.add(SCENERY);
        }
        var levels = new TreeSet<Integer>();
        for (int i = 0; i < track.size(); i++) levels.add(track.layer(i));
        if (levels.size() > 1) for (int y : levels) filters.add(new SiteAim(Group.LEVEL, y));
        return List.copyOf(filters);
    }

    public boolean includes(Track track, int index) { return group.includes(track, index, level); }

    public static AABB bounds(Track track, int index) {
        if (index >= track.tiles().size()) return TrackShape.prop(track.props().get(index - track.tiles().size()));
        var t = track.tiles().get(index);
        return new AABB(t.x(), t.low(), t.z(), t.x() + 1, t.high() + TrackShape.THICKNESS, t.z() + 1);
    }

    public enum Miss { NONE, BLANK, FAR, OBSTRUCTED }

    /** Only the clipped ray is actionable. A longer ray supplies a reason, never an edit target. */
    public record Hit(int index, Miss miss) {}

    public Hit trace(Player player, BlockPos origin, Track track) {
        var from = player.getEyePosition().subtract(Vec3.atLowerCornerOf(origin));
        var look = player.getViewVector(1);
        var stop = player.pick(player.blockInteractionRange(), 1, false);
        var end = stop.getLocation().subtract(Vec3.atLowerCornerOf(origin));
        return trace(track, from, end, look, stop.getType() == HitResult.Type.BLOCK);
    }

    Hit trace(Track track, Vec3 from, Vec3 end, Vec3 look, boolean clipped) {
        int hit = pick(track, from, end);
        if (hit >= 0) return new Hit(hit, Miss.NONE);
        int beyond = pick(track, from, from.add(look.scale(128)));
        if (beyond < 0) return new Hit(-1, Miss.BLANK);
        return new Hit(-1, clipped ? Miss.OBSTRUCTED : Miss.FAR);
    }

    public int pick(Player player, BlockPos anchor, Track track) {
        var from = player.getEyePosition();
        var end = player.pick(player.blockInteractionRange(), 1, false).getLocation();
        var offset = Vec3.atLowerCornerOf(anchor);
        return pick(track, from.subtract(offset), end.subtract(offset));
    }

    public int pick(Track track, Vec3 from, Vec3 end) {
        int hit = -1;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < track.size(); i++) {
            if (!includes(track, i)) continue;
            var box = bounds(track, i);
            double distance = distance(box, from, end);
            if (distance >= nearest) continue;
            if (track.part(i) == Part.SLOPE) {
                // The upper corner of a ramp's enclosing cuboid is empty.
                distance = Double.POSITIVE_INFINITY;
                for (int step = 0; step < TrackShape.STEPS; step++) {
                    distance = Math.min(distance, distance(TrackShape.step(track, i, step), from, end));
                }
            }
            if (distance < nearest) {
                nearest = distance;
                hit = i;
            }
        }
        return hit;
    }

    private static double distance(AABB box, Vec3 from, Vec3 end) {
        if (box.contains(from)) return 0;
        var point = box.clip(from, end);
        return point.isEmpty() ? Double.POSITIVE_INFINITY : point.get().distanceToSqr(from);
    }
}
