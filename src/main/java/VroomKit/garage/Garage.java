package VroomKit.garage;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Lives on one server thread for one loaded world. No shared inventory or selection cache. */
final class Garage {
    record Snapshot(List<Vehicle> cars, List<Blueprint> designs) {
        Snapshot {
            cars = List.copyOf(cars);
            designs = List.copyOf(designs);
        }
    }

    // Handles expire on reload, even when a copy of the same save contains the same car IDs.
    record Handle(UUID token, Vehicle.Id id, long holderVersion) {}

    private final Map<Vehicle.Id, Vehicle> cars = new LinkedHashMap<>();
    private final Map<Blueprint.Key, Blueprint> designs = new LinkedHashMap<>();
    private final Map<UUID, Handle> selections = new LinkedHashMap<>();
    private final Runnable changed;

    Garage(Snapshot snapshot, Runnable changed) {
        this.changed = Objects.requireNonNull(changed);
        for (var design : snapshot.designs()) {
            if (designs.putIfAbsent(design.key(), design) != null) {
                throw new IllegalArgumentException("Duplicate blueprint revision");
            }
        }
        for (var car : snapshot.cars()) {
            if (cars.putIfAbsent(car.id(), car) != null) throw new IllegalArgumentException("Duplicate vehicle ID");
            if (car.source().isPresent() && !designs.containsKey(car.source().get())) {
                throw new IllegalArgumentException("Missing blueprint revision");
            }
        }
    }

    Garage(Runnable changed) {
        this(new Snapshot(List.of(), List.of()), changed);
    }

    Snapshot snapshot() {
        return new Snapshot(List.copyOf(cars.values()), List.copyOf(designs.values()));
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
        return add(owner, name, Vehicle.Spec.FACTORY, Optional.empty());
    }

    Vehicle rebuild(UUID owner, Blueprint.Key key) {
        var design = blueprint(key);
        return add(owner, design.title(), design.spec(), Optional.of(key));
    }

    private Vehicle add(UUID owner, String name, Vehicle.Spec spec, Optional<Blueprint.Key> source) {
        var car = new Vehicle(Vehicle.Id.fresh(), owner, 1, Vehicle.State.BOXED, name, spec, source);
        if (cars.putIfAbsent(car.id(), car) != null) throw new IllegalStateException("Vehicle ID collision");
        changed.run();
        select(owner, car.id());
        return car;
    }

    Vehicle owned(UUID actor, Vehicle.Id id) {
        var car = cars.get(id);
        if (car == null || !car.owner().equals(actor)) throw new IllegalArgumentException("Vehicle unavailable");
        return car;
    }

    Handle select(UUID actor, Vehicle.Id id) {
        var car = owned(actor, id);
        var handle = new Handle(UUID.randomUUID(), id, car.holderVersion());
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
        selections.remove(actor);
    }

    Vehicle rename(UUID actor, Vehicle.Id id, String name) {
        var car = owned(actor, id);
        return update(car, car.edited(name, car.spec()));
    }

    Vehicle paint(UUID actor, Vehicle.Id id, Vehicle.Paint color) {
        var car = owned(actor, id);
        return update(car, car.edited(car.name(), car.spec().painted(color)));
    }

    private Vehicle update(Vehicle current, Vehicle next) {
        if (!current.equals(next)) {
            cars.put(next.id(), next);
            changed.run();
        }
        return next;
    }

    Blueprint saveDesign(UUID actor, Vehicle.Id id) {
        var car = owned(actor, id);
        var design = new Blueprint(Blueprint.Key.fresh(), car.name(), car.spec());
        if (designs.putIfAbsent(design.key(), design) != null) throw new IllegalStateException("Blueprint ID collision");
        changed.run();
        return design;
    }
}
