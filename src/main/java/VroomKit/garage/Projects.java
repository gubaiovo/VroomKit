package VroomKit.garage;

import VroomKit.challenge.SiteParts;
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

    record Build(UUID id, Key key, Vehicle.Id car, String dimension, Point anchor, int turns, Point end,
                 boolean roadOnly, SiteParts fitted) {
        // A missing fitted field in an older journal still means the whole purchased layer.
        Build(UUID id, Key key, Vehicle.Id car, String dimension, Point anchor, int turns, Point end, boolean roadOnly) {
            this(id, key, car, dimension, anchor, turns, end, roadOnly, null);
        }

        Build(UUID id, Key key, Vehicle.Id car, String dimension, Point anchor, int turns, Point end) {
            this(id, key, car, dimension, anchor, turns, end, false);
        }

        Build {
            Objects.requireNonNull(id);
            if (turns < 0 || turns > 3 || (key == null) != (end != null) || roadOnly && (key == null || car != null)
                    || fitted != null && (fitted.empty() || key == null || car != null || roadOnly)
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

        private LocalWork.Design design(WorkShelf shelf) {
            var full = work(shelf).design();
            if (!roadOnly) return full;
            if (!(full instanceof Road road) || !road.hasScenery()) throw new WorldFile.Fault("No optional scenery");
            return road.roadOnly();
        }

        Road plan(WorkShelf shelf) {
            if (!(work(shelf).design() instanceof Road road)) throw new WorldFile.Fault("Missing road plan");
            return road;
        }

        SiteParts installed(WorkShelf shelf) {
            if (fitted != null) return fitted;
            var layer = roadOnly ? SiteParts.Group.ROAD : SiteParts.Group.ALL;
            return SiteParts.EMPTY.fill(plan(shelf).track(), layer, 0);
        }

        /** Empty sites are removed. An exact whole layer returns to the original compact representation. */
        Build withPieces(WorkShelf shelf, SiteParts pieces) {
            var plan = plan(shelf).track();
            if (pieces.empty()) throw new IllegalArgumentException("Remove the last piece instead");
            pieces.resolve(plan);
            boolean whole = pieces.original(plan, false);
            boolean road = !whole && pieces.original(plan, true);
            return new Build(id, key, null, dimension, anchor, turns, null, road, whole || road ? null : pieces);
        }

        boolean edits(Build old, WorkShelf shelf) {
            return !equals(old) && (fitted != null || old.fitted != null) && key != null && key.equals(old.key)
                    && car == null && old.car == null && dimension.equals(old.dimension) && anchor.equals(old.anchor)
                    && turns == old.turns && work(shelf).design() instanceof Road;
        }

        /** Partial sets use the editor. A layer toggle never buys or discards unrelated pieces. */
        Build switchLayer(WorkShelf shelf) {
            if (key == null || car != null || fitted != null) return null;
            var source = work(shelf);
            var full = shelf.sceneFor(source);
            if (full == null) return null;
            boolean strip = !roadOnly && full.key().equals(key);
            return new Build(id, full.key(), null, dimension, anchor, turns, null, strip);
        }

        LocalWork.Design rotated(WorkShelf shelf) {
            var design = design(shelf);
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
            var spec = new Vehicle.Spec(body.tuning(), paint, body.shell());
            var name = original.title();
            if (name.codePointCount(0, name.length()) > 24) name = name.substring(0, name.offsetByCodePoints(0, 24)).strip();
            if (name.isBlank()) name = key.code();
            return new Vehicle(car, shelf.owner(), 2, Vehicle.State.BOXED, name, spec, Optional.empty(),
                    Vehicle.Plate.EMPTY, Vehicle.Origin.REBUILT);
        }

        Map<String, Integer> bill(WorkShelf shelf, boolean removing) {
            if (end != null) return Map.of("span", removing ? -1 : 1);
            var design = design(shelf);
            if (design instanceof Body != (car != null) || car != null && removing) {
                throw new IllegalArgumentException("Vehicle identity mismatch");
            }
            if (fitted != null) fitted.resolve(plan(shelf).track());
            var items = new HashMap<>(fitted == null ? design.bill() : fitted.bill());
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
            if (b.fitted != null) b.fitted.resolve(b.plan(shelf).track());
            if (!ids.add(b.id) || b.car != null && !cars.add(b.car) || b.key != null && shelf.find(b.key) == null) {
                throw new WorldFile.Fault("Duplicate or missing build reference");
            }
        }
        if (pending != null) {
            var order = pending.build;
            if (order.car != null && cars.contains(order.car)) {
                throw new WorldFile.Fault("Stale build request");
            }
            if (!charge(shelf, builds, order, pending.removing).equals(pending.charged())
                    || pending.batch != null && receipt.equals(pending.batch.id().toString())) {
                throw new WorldFile.Fault("Construction bill changed");
            }
        }
    }

    record Suggestion(int index, LocalWork work, Build ongoing) {}

    /** A finished road must not hide an older unbuilt drawing or point back to a superseded revision. */
    Suggestion suggest(String dimension) {
        var entries = shelf.entries().reversed();
        var seen = new HashSet<String>();
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            if (!seen.add(entry.key().workId())) continue;
            var work = entry.work();
            if (!(work.design() instanceof Road)) continue;
            var ongoing = trackFor(work, dimension);
            if (ongoing != null) {
                if (entry.key().equals(ongoing.key)) return new Suggestion(i, work, ongoing);
                continue;
            }
            if (builds.stream().noneMatch(b -> entry.key().equals(b.key) && dimension.equals(b.dimension))) {
                return new Suggestion(i, work, null);
            }
        }
        return null;
    }

    /** Only a single matching installation can be offered without an explicit site selection. */
    Build trackFor(LocalWork work, String dimension) {
        if (!(work.design() instanceof Road road) || shelf.match(work) != WorkShelf.Match.SAME) {
            return null;
        }
        Build match = null;
        for (var installed : builds) {
            if (!dimension.equals(installed.dimension) || installed.key == null) continue;
            if (installed.fitted != null) {
                if (!work.key().equals(installed.key) || installed.fitted.pieces().size() == road.track().size()) continue;
            } else {
                if (!road.hasScenery()) continue;
                var next = installed.switchLayer(shelf);
                if (next == null || next.roadOnly || !work.key().equals(next.key)) continue;
            }
            if (match != null) return null;
            match = installed;
        }
        return match;
    }

    Map<String, Integer> charge(Build order, boolean removing) {
        return charge(shelf, builds, order, removing);
    }

    private static Map<String, Integer> charge(WorkShelf shelf, List<Build> builds, Build order, boolean removing) {
        var previous = builds.stream().filter(b -> b.id.equals(order.id)).findFirst().orElse(null);
        if (removing) {
            if (!order.equals(previous)) throw new WorldFile.Fault("Unknown build");
            return order.bill(shelf, true);
        }
        if (previous == null) return order.bill(shelf, false);
        if (!order.edits(previous, shelf) && !order.equals(previous.switchLayer(shelf))) {
            throw new WorldFile.Fault("Stale scene request");
        }
        var items = new HashMap<>(order.bill(shelf, false));
        previous.bill(shelf, true).forEach((key, amount) -> items.merge(key, amount, Integer::sum));
        items.values().removeIf(n -> n == 0);
        return Map.copyOf(items);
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
        next.removeIf(build -> build.id.equals(pending.build.id));
        if (!pending.removing) next.add(pending.build);
        return new Projects(shelf, next, expected, null);
    }
}
