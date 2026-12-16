package VroomKit.challenge;

import VroomKit.challenge.Track.Part;
import VroomKit.challenge.Track.Prop;
import VroomKit.challenge.Track.Tile;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;

/** A roof may bridge a doorway. Other raised scenery needs a solid panel or terrain directly below. */
final class Scenery {
    private Scenery() {}

    static void validate(List<Tile> road, List<Prop> props) {
        var supported = new HashSet<Prop>();
        var search = new ArrayDeque<Prop>();
        for (int i = 0; i < props.size(); i++) {
            var p = props.get(i);
            double top = p.y() + p.part().height;
            for (var t : road) {
                if (p.x() == t.x() && p.z() == t.z() && top > t.low() && p.y() < t.high() + 1) {
                    throw new IllegalArgumentException("Scenery obstructs the road or its headroom");
                }
            }
            for (int j = 0; j < i; j++) {
                var other = props.get(j);
                if (other.x() == p.x() && other.z() == p.z()
                        && p.y() < other.y() + other.part().height && other.y() < top) {
                    throw new IllegalArgumentException("Overlapping scenery");
                }
            }
            if (p.y() == 0) {
                supported.add(p);
                search.add(p);
            }
        }
        while (!search.isEmpty()) {
            var base = search.remove();
            for (var p : props) {
                if (supported.contains(p)) continue;
                boolean above = (base.part() == Part.WALL || base.part() == Part.RIDGE)
                        && base.x() == p.x() && base.z() == p.z() && base.y() + base.part().height == p.y();
                boolean joined = base.part() == Part.ROOF && p.part() == Part.ROOF && base.y() == p.y()
                        && Math.abs(base.x() - p.x()) + Math.abs(base.z() - p.z()) == 1;
                if (above || joined) {
                    supported.add(p);
                    search.add(p);
                }
            }
        }
        if (supported.size() != props.size()) throw new IllegalArgumentException("Floating scenery");
    }
}
