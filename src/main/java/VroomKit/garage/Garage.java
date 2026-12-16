package VroomKit.garage;

import VroomKit.control.DrivingRange;
import VroomKit.workshop.Materials;
import VroomKit.workshop.Workbench;
import VroomKit.workshop.Workbench.Result;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;

/** Lives on one server thread for one loaded world. No shared inventory or selection cache. */
final class Garage {
    record Snapshot(List<Vehicle> cars, List<Blueprint> designs, List<ScenePiece> parts) {
        Snapshot(List<Vehicle> cars, List<Blueprint> designs) {
            this(cars, designs, List.of());
        }

        Snapshot {
            cars = List.copyOf(cars);
            designs = List.copyOf(designs);
            parts = List.copyOf(parts);
        }
    }

    // Handles expire on reload, even when a copy of the same save contains the same car IDs.
    record Handle(UUID token, Vehicle.Id id, long holderVersion) {}

    private final Map<Vehicle.Id, Vehicle> cars = new LinkedHashMap<>();
    private final Map<Blueprint.Key, Blueprint> designs = new LinkedHashMap<>();
    private final Map<UUID, Handle> selections = new LinkedHashMap<>();
    // A physical kit is just a reference. An outing also has a fresh, world-local token.
    record Key(Vehicle.Id id, long version) {}
    record Outing(UUID token, UUID owner, Key key) {}

    private final Map<UUID, Outing> outings = new LinkedHashMap<>();
    private record Editing(UUID token, Vehicle expected) {}
    private final Map<UUID, Editing> edits = new LinkedHashMap<>();
    final SceneActions scenes = new SceneActions();
    private List<ScenePiece> parts;
    private final Runnable changed;
    private DrivingRange range = DrivingRange.DEFAULT;

    DrivingRange range() {
        return range;
    }

    void setRange(DrivingRange next) {
        if (!outings.isEmpty()) throw new IllegalArgumentException("Pack the car before changing range");
        range = next;
    }

    Garage(Snapshot snapshot, Runnable changed) {
        this.changed = Objects.requireNonNull(changed);
        for (var design : snapshot.designs()) {
            if (designs.putIfAbsent(design.key(), design) != null) {
                throw new IllegalArgumentException("Duplicate blueprint revision");
            }
        }
        for (var car : snapshot.cars()) {
            if (car.state() != Vehicle.State.BOXED) throw new IllegalArgumentException("Unexpected saved outing");
            if (cars.putIfAbsent(car.id(), car) != null) throw new IllegalArgumentException("Duplicate vehicle ID");
            if (car.source().isPresent() && !designs.containsKey(car.source().get())) {
                throw new IllegalArgumentException("Missing blueprint revision");
            }
        }
        parts = snapshot.parts();
        ScenePiece.check(parts);
        for (var part : parts) {
            var vehicle = cars.get(part.car());
            if (vehicle == null || vehicle.holderVersion() < 2) {
                throw new IllegalArgumentException("Scene has no paired car");
            }
        }
    }

    Garage(Runnable changed) {
        this(new Snapshot(List.of(), List.of()), changed);
    }

    Snapshot snapshot() {
        // Display entities and control sessions are never saved. Every complete save
        // must be independently loadable even if it was taken in mid-air.
        return new Snapshot(cars.values().stream().map(c -> c.in(Vehicle.State.BOXED)).toList(),
                List.copyOf(designs.values()), parts);
    }

    List<Vehicle> ownedBy(UUID owner) {
        return cars.values().stream().filter(car -> car.owner().equals(owner)).toList();
    }

    List<Blueprint> blueprints() {
        return List.copyOf(designs.values());
    }

    Blueprint blueprint(Blueprint.Key key) {
        var design = designs.get(key);
        if (design == null) throw new IllegalArgumentException("Unknown blueprint revision");
        return design;
    }

    Vehicle create(UUID owner, String name) {
        return create(owner, name, Vehicle.Origin.STARTER);
    }

    Vehicle create(UUID owner, String name, Vehicle.Origin origin) {
        return add(owner, name, origin.starter(), Optional.empty(), origin);
    }

    Vehicle rebuild(UUID owner, Blueprint.Key key) {
        var design = blueprint(key);
        return add(owner, design.title(), design.spec(), Optional.of(key), Vehicle.Origin.DESIGN);
    }

    private Vehicle add(UUID owner, String name, Vehicle.Spec spec, Optional<Blueprint.Key> source, Vehicle.Origin origin) {
        var car = new Vehicle(Vehicle.Id.fresh(), owner, 1, Vehicle.State.BOXED, name, spec, source,
                Vehicle.Plate.EMPTY, origin);
        if (cars.putIfAbsent(car.id(), car) != null) throw new IllegalStateException("Vehicle ID collision");
        changed.run();
        select(owner, car.id());
        return car;
    }

    /** Recovery may repeat a grant after the garage save and before the inventory receipt. */
    void receive(Vehicle car) {
        if (car.holderVersion() != 2 || car.state() != Vehicle.State.BOXED) {
            throw new IllegalArgumentException("Expected a newly paired boxed vehicle");
        }
        var previous = cars.putIfAbsent(car.id(), car);
        if (previous == null) changed.run();
        else if (!car.equals(previous)) throw new WorldFile.Fault("Conflicting car " + car.id().shortCode());
    }

    Vehicle owned(UUID actor, Vehicle.Id id) {
        var car = cars.get(id);
        if (car == null || !car.owner().equals(actor)) throw new IllegalArgumentException("Vehicle unavailable");
        return car;
    }

    Vehicle pair(UUID actor, Vehicle.Id id) {
        var updated = owned(actor, id).paired();
        cars.put(id, updated);
        select(actor, id);
        changed.run();
        return updated;
    }

    Vehicle resolveKey(UUID actor, Key key) {
        var car = owned(actor, key.id());
        if (key.version() < 2 || car.holderVersion() != key.version()) {
            throw new IllegalArgumentException("Stale kit");
        }
        return car;
    }

    Outing deploy(UUID actor, Key key) {
        var car = resolveKey(actor, key);
        if (shelved(car.id()) || car.state() != Vehicle.State.BOXED || outings.containsKey(actor)) {
            throw new IllegalArgumentException("An outing or display is already active");
        }
        var outing = new Outing(UUID.randomUUID(), actor, key);
        outings.put(actor, outing);
        cars.put(car.id(), car.in(Vehicle.State.DEPLOYED));
        return outing;
    }

    boolean active(Outing outing) {
        return outing.equals(outings.get(outing.owner()));
    }

    boolean pack(Outing outing) {
        if (!active(outing)) return false;
        var car = resolveKey(outing.owner(), outing.key());
        cars.put(car.id(), car.in(Vehicle.State.BOXED));
        outings.remove(outing.owner());
        return true;
    }

    Handle select(UUID actor, Vehicle.Id id) {
        var car = owned(actor, id);
        var handle = new Handle(UUID.randomUUID(), id, car.holderVersion());
        edits.remove(actor);
        selections.put(actor, handle);
        return handle;
    }

    Optional<Vehicle> selected(UUID actor) {
        return Optional.ofNullable(selections.get(actor)).flatMap(handle -> resolve(actor, handle));
    }

    Optional<Vehicle> resolve(UUID actor, Handle handle) {
        if (!handle.equals(selections.get(actor))) return Optional.empty();
        var car = cars.get(handle.id());
        return car != null && car.owner().equals(actor) && car.holderVersion() == handle.holderVersion()
                ? Optional.of(car) : Optional.empty();
    }

    void clearSelection(UUID actor) {
        edits.remove(actor);
        selections.remove(actor);
    }

    boolean reserved(String dimension, BlockPos pos) {
        return parts.stream().anyMatch(part -> part.dimension().equals(dimension) && part.pos().equals(pos));
    }

    Optional<Vehicle> linked(ScenePiece part) {
        return parts.contains(part) ? Optional.ofNullable(cars.get(part.car())) : Optional.empty();
    }

    List<ScenePiece> parts(Vehicle.Id id) {
        return parts.stream().filter(part -> part.car().equals(id)).toList();
    }

    boolean shelved(Vehicle.Id id) {
        return parts.stream().anyMatch(p -> p.car().equals(id) && p.kind() == ScenePiece.Kind.CASE);
    }

    void setParts(UUID actor, Key key, List<ScenePiece> expected, List<ScenePiece> next) {
        var car = resolveKey(actor, key);
        if (car.state() != Vehicle.State.BOXED || !parts(key.id()).equals(expected)
                || next.stream().anyMatch(piece -> !piece.car().equals(key.id()))) {
            throw new IllegalArgumentException("Scene has changed");
        }
        var all = new java.util.ArrayList<>(parts);
        all.removeIf(piece -> piece.car().equals(key.id()));
        all.addAll(next);
        ScenePiece.check(all);
        parts = List.copyOf(all);
        edits.remove(actor);
        changed.run();
    }

    Vehicle inscribe(UUID actor, Vehicle.Id id, String name, Vehicle.Plate plate) {
        return inscribe(actor, id, name, plate, owned(actor, id).spec().paint());
    }

    Vehicle inscribe(UUID actor, Vehicle.Id id, String name, Vehicle.Plate plate, Vehicle.Paint paint) {
        if (shelved(id)) throw new IllegalArgumentException("Take the display down first");
        var car = owned(actor, id);
        var next = car.inscribed(name, plate).edited(name, car.spec().painted(paint));
        if (!next.equals(car)) {
            cars.put(id, next);
            changed.run();
        }
        return next;
    }

    Vehicle edit(UUID actor, Vehicle.Id id, String name, Vehicle.Paint color) {
        if (shelved(id)) throw new IllegalArgumentException("Take the display down first");
        var current = owned(actor, id);
        var next = current.edited(name, current.spec().painted(color));
        if (!current.equals(next)) {
            cars.put(next.id(), next);
            changed.run();
        }
        return next;
    }

    private Optional<Blueprint> previous(Vehicle.Id car) {
        var work = Blueprint.Key.history(car);
        return designs.values().stream().filter(b -> b.key().workId().equals(work))
                .max(java.util.Comparator.comparingInt(b -> b.key().revision()));
    }

    Workbench.View begin(UUID actor, Vehicle.Id id) {
        var car = owned(actor, id);
        if (shelved(id) || car.state() != Vehicle.State.BOXED || outings.containsKey(actor)) {
            throw new IllegalArgumentException("Pack before editing");
        }
        var token = UUID.randomUUID();
        edits.put(actor, new Editing(token, car));
        return new Workbench.View(token, car.holderVersion(), id.shortCode(), car.name(),
                car.spec().paint().name().toLowerCase(Locale.ROOT), car.spec().build(),
                previous(id).map(b -> b.spec().build()));
    }

    Result assemble(UUID actor, Workbench.Apply request, Function<Map<String, Integer>, Result> exchange) {
        var editing = edits.get(actor);
        if (editing == null || !editing.token().equals(request.token())) return Result.STALE;
        var car = editing.expected();
        // Records are immutable. Replacing one, even with an identical set of parts,
        // invalidates any proposals issued before a trip, re-pairing or edit.
        if (cars.get(car.id()) != car || request.version() != car.holderVersion()
                || car.state() != Vehicle.State.BOXED || outings.containsKey(actor)) return Result.STALE;
        Vehicle next;
        try {
            next = car.edited(car.name(), car.spec().assembled(request.proposed()));
        } catch (IllegalArgumentException malformed) {
            return Result.CONFLICT;
        }
        if (!car.equals(next)) {
            var cost = Materials.delta(car.spec().body(), next.spec().body(), car.spec().tuning(), next.spec().tuning());
            Blueprint backup = null;
            if (car.spec().tuning().board() != next.spec().tuning().board()) {
                int last = previous(car.id()).map(b -> b.key().revision()).orElse(0);
                if (last == Integer.MAX_VALUE) return Result.FULL;
                var key = new Blueprint.Key(Blueprint.Key.history(car.id()), last + 1);
                backup = new Blueprint(key, car.name(), car.spec());
            }
            var result = exchange.apply(cost);
            if (result != Result.OK) return result;
            if (backup != null) designs.put(backup.key(), backup);
            cars.put(car.id(), next);
            changed.run();
        }
        edits.remove(actor);
        return Result.OK;
    }

    Blueprint saveDesign(UUID actor, Vehicle.Id id) {
        var car = owned(actor, id);
        var design = new Blueprint(Blueprint.Key.fresh(), car.name(), car.spec());
        if (designs.putIfAbsent(design.key(), design) != null) throw new IllegalStateException("Blueprint ID collision");
        changed.run();
        return design;
    }
}
