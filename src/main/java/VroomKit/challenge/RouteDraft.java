package VroomKit.challenge;

import VroomKit.challenge.LocalWork.*;
import VroomKit.challenge.Track.Part;
import VroomKit.challenge.Track.Tile;
import java.util.ArrayList;
import java.util.List;

/** Local editing only. A single origin is a useful draft but cannot be saved or built. */
public record RouteDraft(List<Pin> path, boolean markers, boolean stop) {
    public RouteDraft {
        path = List.copyOf(path);
        if (path.isEmpty() || !path.getFirst().equals(new Pin(0, 0, 0))) throw new IllegalArgumentException();
        if (path.size() > 1) resolve(path, markers, stop);
    }

    public static RouteDraft start(boolean markers) {
        return new RouteDraft(List.of(new Pin(0, 0, 0)), markers, false);
    }

    public static RouteDraft of(Design source) {
        if (source instanceof Pins pins) return new RouteDraft(pins.points(), true, pins.stop());
        var road = (Road) source;
        return new RouteDraft(road.track().tiles().stream().map(t -> new Pin(t.x(), 0, t.z())).toList(), false, false);
    }

    private static Design resolve(List<Pin> points, boolean markers, boolean stop) {
        if (markers) return new Pins(points, stop);
        if (points.stream().anyMatch(p -> p.y() != 0)) throw new IllegalArgumentException();
        return new Road(Track.connect(points.stream().map(p -> new Tile(p.x(), p.z(), Part.STRAIGHT)).toList()));
    }

    public Design design() { return resolve(path, markers, stop); }

    public RouteDraft rotate() {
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
        return new RouteDraft(next, markers, stop);
    }

    public RouteDraft elevation(int i, int direction) {
        if (!markers || i <= 0 || i >= path.size()) return this;
        var next = new ArrayList<>(path);
        var pin = path.get(i);
        next.set(i, new Pin(pin.x(), pin.y() + Integer.signum(direction), pin.z()));
        return new RouteDraft(next, true, stop);
    }
}
