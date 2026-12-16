package VroomKit.challenge;

import VroomKit.challenge.SiteParts.Group;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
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
        return new AABB(t.x(), t.low(), t.z(), t.x() + 1, t.high() + .10, t.z() + 1);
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
            var point = box.clip(from, end);
            if (point.isEmpty()) continue;
            double distance = point.get().distanceToSqr(from);
            if (distance < nearest) {
                nearest = distance;
                hit = i;
            }
        }
        return hit;
    }
}
