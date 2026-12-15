package VroomKit.garage;

import VroomKit.challenge.LocalWork;
import VroomKit.challenge.LocalWork.Body;
import VroomKit.challenge.LocalWork.Key;
import VroomKit.challenge.LocalWork.Pins;
import VroomKit.challenge.LocalWork.Road;
import VroomKit.challenge.Span;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;

/** World-local placements, source links and a single unacknowledged construction receipt. */
record Projects(WorkShelf shelf, List<Build> builds, String receipt, Order pending) {
    static final String KIT = "assembled_kit";
    record Point(int x, int y, int z) {
        Point(BlockPos pos) { this(pos.getX(), pos.getY(), pos.getZ()); }
        BlockPos pos() { return new BlockPos(x, y, z); }
    }

    record Build(UUID id, Key key, Vehicle.Id car, String dimension, Point anchor, int turns, Point end) {
        Build {
            Objects.requireNonNull(id);
            if (turns < 0 || turns > 3 || (key == null) != (end != null)
                    || car != null && (anchor != null || end != null || dimension != null || turns != 0)
                    || car == null && (anchor == null || dimension == null || dimension.isBlank())
                    || end != null && (turns != 0 || new Span(anchor.pos(), end.pos()).problem() != Span.Problem.NONE)) {
                throw new IllegalArgumentException("Invalid construction");
            }
        }

        static Build make(LocalWork work, String dimension, BlockPos pos, int turns) {
            if (work.design() instanceof Body) {
                return new Build(UUID.randomUUID(), work.key(), Vehicle.Id.fresh(), null, null, 0, null);
            }
            return new Build(UUID.randomUUID(), work.key(), null, dimension, new Point(pos), turns, null);
        }

        static Build bridge(String dimension, Span span) {
            return new Build(UUID.randomUUID(), null, null, dimension, new Point(span.from()), 0, new Point(span.to()));
        }

        Span span() { return new Span(anchor.pos(), end.pos()); }

        LocalWork work(WorkShelf shelf) {
            var entry = shelf.find(key);
            if (entry == null) throw new WorldFile.Fault("Source revision missing");
            return entry.work();
        }

        LocalWork.Design rotated(WorkShelf shelf) {
            var design = work(shelf).design();
            for (int i = 0; i < turns; i++) {
                design = switch (design) {
                    case Road road -> road.clockwise();
                    case Pins pins -> pins.clockwise();
                    case Body body -> throw new IllegalArgumentException("Can't turn a boxed car");
                };
            }
            return design;
        }

        Vehicle replica(WorkShelf shelf) {
            var original = work(shelf);
            var body = (Body) original.design();
            var paint = Vehicle.Paint.valueOf(body.paint().toUpperCase(Locale.ROOT));
            var spec = new Vehicle.Spec("vroomkit:short", body.tires(), paint, body.shell());
            var name = original.title();
            if (name.codePointCount(0, name.length()) > 24) name = name.substring(0, name.offsetByCodePoints(0, 24)).strip();
            if (name.isBlank()) name = key.code();
            return new Vehicle(car, shelf.owner(), 2, Vehicle.State.BOXED, name, spec, Optional.empty(),
                    Vehicle.Plate.EMPTY, Vehicle.Origin.REBUILT);
        }

        Map<String, Integer> bill(WorkShelf shelf, boolean removing) {
            if (end != null) return Map.of("span", removing ? -1 : 1);
            var design = work(shelf).design();
            if (design instanceof Body != (car != null) || car != null && removing) {
                throw new IllegalArgumentException("Vehicle identity mismatch");
            }
            var items = new HashMap<>(design.bill());
            if (car != null) items.put(KIT, -1);
            if (removing) items.replaceAll((key, amount) -> -amount);
            return Map.copyOf(items);
        }
    }

    record Order(Build build, boolean removing, InventoryCommit batch) {
        Map<String, Integer> charged() {
            if (batch == null) return Map.of();
            var totals = new HashMap<String, Integer>();
            batch.bill().forEach((id, n) -> totals.merge(id.startsWith("planks@") ? "planks" : id, n, Integer::sum));
            return Map.copyOf(totals);
        }
    }

    Projects {
        Objects.requireNonNull(shelf);
        if (!receipt.isEmpty()) UUID.fromString(receipt);
        builds = List.copyOf(builds);
        var ids = new HashSet<UUID>();
        var cars = new HashSet<Vehicle.Id>();
        for (var b : builds) {
            if (!ids.add(b.id) || b.car != null && !cars.add(b.car) || b.key != null && shelf.find(b.key) == null) {
                throw new WorldFile.Fault("Duplicate or missing build reference");
            }
        }
        if (pending != null) {
            var order = pending.build;
            if (pending.removing ? !builds.contains(order) : ids.contains(order.id) || order.car != null && cars.contains(order.car)) {
                throw new WorldFile.Fault("Stale build request");
            }
            if (!order.bill(shelf, pending.removing).equals(pending.charged())
                    || pending.batch != null && receipt.equals(pending.batch.id().toString())) {
                throw new WorldFile.Fault("Construction bill changed");
            }
        }
    }

    static Projects empty(UUID owner) { return new Projects(WorkShelf.empty(owner), List.of(), "", null); }

    Projects save(WorkShelf updated) {
        if (pending != null || !updated.owner().equals(shelf.owner()) || !updated.entries().containsAll(shelf.entries())) {
            throw new WorldFile.Fault("Invalid revision history");
        }
        return new Projects(updated, builds, receipt, null);
    }

    Projects relocate(Build old, Span target) {
        if (pending != null || old.end == null || !builds.contains(old)) throw new WorldFile.Fault("Unknown bridge");
        var next = new ArrayList<>(builds);
        next.set(next.indexOf(old), new Build(old.id, null, null, old.dimension,
                new Point(target.from()), 0, new Point(target.to())));
        return new Projects(shelf, next, receipt, null);
    }

    Projects prepare(Order order) {
        if (pending != null) throw new WorldFile.Fault("Outstanding build transaction");
        return new Projects(shelf, builds, receipt, Objects.requireNonNull(order));
    }

    Projects finish(String marker) {
        String expected = pending.batch == null ? receipt : pending.batch.id().toString();
        if (!expected.equals(marker)) throw new WorldFile.Fault("Player and work receipts disagree");
        var next = new ArrayList<>(builds);
        if (pending.removing) next.remove(pending.build);
        else next.add(pending.build);
        return new Projects(shelf, next, expected, null);
    }
}
