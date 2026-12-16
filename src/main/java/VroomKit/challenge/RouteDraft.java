package VroomKit.challenge;

import VroomKit.challenge.LocalWork.*;
import VroomKit.challenge.Track.Part;
import VroomKit.challenge.Track.Prop;
import VroomKit.challenge.Track.Tile;
import java.util.ArrayList;
import java.util.List;

/** Local editing only. A single origin is a useful draft but cannot be saved or built. */
public record RouteDraft(List<Pin> path, boolean markers, boolean stop, Track layers) {
    public RouteDraft(List<Pin> path, boolean markers, boolean stop) {
        this(path, markers, stop, null);
    }

    public RouteDraft {
        path = List.copyOf(path);
        if (path.isEmpty() || !path.getFirst().equals(new Pin(0, 0, 0))) throw new IllegalArgumentException();
        if (layers != null) {
            if (markers || !layers.layered() || !path.equals(points(layers))) throw new IllegalArgumentException();
        } else if (path.size() > 1) resolve(path, markers, stop);
    }

    public static RouteDraft start(boolean markers) {
        return new RouteDraft(List.of(new Pin(0, 0, 0)), markers, false);
    }

    public static RouteDraft of(Design source) {
        if (source instanceof Pins pins) return new RouteDraft(pins.points(), true, pins.stop());
        var track = ((Road) source).track();
        return new RouteDraft(points(track), false, false, track.layered() ? track : null);
    }

    private static List<Pin> points(Track track) {
        return track.tiles().stream().map(t -> new Pin(t.x(), 0, t.z())).toList();
    }

    private static Design resolve(List<Pin> points, boolean markers, boolean stop) {
        if (markers) return new Pins(points, stop);
        if (points.stream().anyMatch(p -> p.y() != 0)) throw new IllegalArgumentException();
        return new Road(Track.connect(points.stream().map(p -> new Tile(p.x(), p.z(), Part.STRAIGHT)).toList()));
    }

    public Design design() { return layers == null ? resolve(path, markers, stop) : new Road(layers); }

    public List<Prop> props() { return layers == null ? List.of() : layers.props(); }

    public RouteDraft rotate() {
        if (layers != null) return of(new Road(layers.clockwise(0)));
        return new RouteDraft(path.stream().map(Pin::clockwise).toList(), markers, stop);
    }

    public int index(int x, int z) {
        for (int i = path.size() - 1; i >= 0; i--) {
            var point = path.get(i);
            if (point.x() == x && point.z() == z) return i;
        }
        return -1;
    }

    public boolean corner(int i) {
        if (markers || i < 1 || i + 1 >= path.size()) return false;
        var before = path.get(i - 1);
        var after = path.get(i + 1);
        return before.x() != after.x() && before.z() != after.z();
    }

    public RouteDraft click(int x, int z, boolean remove) {
        int i = index(x, z);
        var next = new ArrayList<>(path);
        if (remove) {
            if (i <= 0) return this;
            if (markers) next.remove(i);
            else next.subList(i, next.size()).clear();
        } else if (corner(i)) {
            return of(((Road) design()).turn(i));
        } else if (i >= 0) return this;
        else if (markers) next.add(new Pin(x, 0, z));
        else {
            var last = next.getLast();
            var end = new Pin(x, 0, z);
            int dx = Integer.compare(end.x(), last.x()), dz = Integer.compare(end.z(), last.z());
            if (dx != 0 && dz != 0) throw new IllegalArgumentException("Start a new straight at the tray");
            while (!last.equals(end)) {
                last = new Pin(last.x() + dx, 0, last.z() + dz);
                next.add(last);
            }
        }
        if (layers == null) return new RouteDraft(next, markers, stop);
        if (next.size() == 1 && props().isEmpty()) return start(false);
        var base = ((Road) resolve(next, false, false)).track();
        var fitted = new ArrayList<>(base.tiles());
        for (int j = 1; j < Math.min(fitted.size() - 1, layers.tiles().size() - 1); j++) {
            fitted.set(j, layers.tiles().get(j));
        }
        return of(new Road(new Track(fitted, props())));
    }

    /** Click the first and last deck cells. Reserve two straight approaches at each end. */
    public RouteDraft bridge(int start, int end) {
        int first = Math.min(start, end), last = Math.max(start, end);
        if (markers || first < 3 || last + 3 >= path.size()) throw new IllegalArgumentException("No approach");
        var tiles = new ArrayList<>(((Road) design()).track().tiles());
        for (int i = first - 2; i <= last + 2; i++) {
            var t = tiles.get(i);
            if (t.part() != Part.STRAIGHT || t.low() != 0) throw new IllegalArgumentException("Expected a level straight");
            int from = Math.min(2, Math.min(i - first + 2, last + 3 - i));
            int to = Math.min(2, Math.min(i - first + 3, last + 2 - i));
            tiles.set(i, new Tile(t.x(), t.z(), from == to ? Part.BRIDGE : Part.SLOPE, from, to));
        }
        return of(new Road(new Track(tiles, props())));
    }

    /** Only a complete run back to ground level can be edited in one step. */
    public RouteDraft flatten(int index) {
        if (layers == null || index < 0 || index >= path.size()) return this;
        var tiles = new ArrayList<>(layers.tiles());
        var selected = tiles.get(index).part();
        if (selected != Part.BRIDGE && selected != Part.SLOPE) return this;
        int start = index, end = index;
        while (tiles.get(start).fromHalf() > 0) start--;
        while (tiles.get(end).toHalf() > 0) end++;
        for (int i = start; i <= end; i++) {
            var t = tiles.get(i);
            tiles.set(i, new Tile(t.x(), t.z(), t.part() == Part.CORNER ? Part.CORNER : Part.STRAIGHT));
        }
        return of(new Road(new Track(tiles, props())));
    }

    public Prop top(int x, int z) {
        Prop highest = null;
        for (var prop : props()) {
            if (prop.x() == x && prop.z() == z && (highest == null || highest.y() < prop.y())) highest = prop;
        }
        return highest;
    }

    /** Snap roofs to a neighboring roofline when spanning a doorway. */
    public int base(int x, int z, Part material) {
        var support = top(x, z);
        if (support != null) return (int) Math.ceil(support.y() + support.part().height);
        int y = 0;
        if (material == Part.ROOF) {
            for (var p : props()) {
                if (p.part() == Part.ROOF && Math.abs(p.x() - x) + Math.abs(p.z() - z) == 1) y = Math.max(y, p.y());
            }
        }
        return y;
    }

    public RouteDraft decorate(int x, int z, Part part, boolean remove) {
        if (markers || path.size() < 2 || !part.scenery()) throw new IllegalArgumentException("Expected a road and decor");
        var decor = new ArrayList<>(props());
        if (remove) {
            if (!decor.remove(top(x, z))) return this;
        } else decor.add(new Prop(x, base(x, z, part), z, part));
        return of(new Road(new Track(((Road) design()).track().tiles(), decor)));
    }

    public RouteDraft elevation(int i, int direction) {
        if (!markers || i <= 0 || i >= path.size()) return this;
        var next = new ArrayList<>(path);
        var pin = path.get(i);
        next.set(i, new Pin(pin.x(), pin.y() + Integer.signum(direction), pin.z()));
        return new RouteDraft(next, true, stop);
    }
}
