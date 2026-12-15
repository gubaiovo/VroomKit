package VroomKit.garage;

import VroomKit.challenge.Starbridge;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** The committed history is both the collection and the shuffle bag's source of truth. */
record Album(UUID owner, String pool, List<Draw> draws, Hold hold) {
    record Draw(UUID operation, UUID box, Starbridge prize, Vehicle.Id car) {
        Draw {
            Objects.requireNonNull(operation);
            Objects.requireNonNull(box);
            if (prize.car() != (car != null)) throw new IllegalArgumentException("Invalid series car");
        }
    }

    record Hold(UUID box, InventoryCommit debit) {
        Hold {
            Objects.requireNonNull(box);
            var slots = debit.slots();
            if (slots.size() != 2 || slots.stream().anyMatch(s -> s.replacement() != null)
                    || !slots.getFirst().item().equals(Parcel.CASE)
                    || slots.getFirst().before() != 1 || slots.getFirst().after() != 0
                    || !slots.getLast().item().equals(Starbridge.KEY)
                    || slots.getLast().before() - slots.getLast().after() != 1) {
                throw new IllegalArgumentException("Expected one sealed box and one key");
            }
        }
    }

    Album {
        Objects.requireNonNull(owner);
        if (!Starbridge.POOL.equals(pool)) throw new IllegalArgumentException("Unknown series version");
        draws = List.copyOf(draws);
        var ids = new HashSet<UUID>();
        var boxes = new HashSet<UUID>();
        var cars = new HashSet<Vehicle.Id>();
        var cycle = EnumSet.noneOf(Starbridge.class);
        for (var draw : draws) {
            if (!ids.add(draw.operation()) || !boxes.add(draw.box()) || !cycle.add(draw.prize())
                    || draw.car() != null && !cars.add(draw.car())) throw new WorldFile.Fault("Repeated series draw");
            if (cycle.size() == Starbridge.ALL.size()) cycle.clear();
        }
        if (hold != null && (ids.contains(hold.debit().id()) || boxes.contains(hold.box()))) {
            var last = draws.getLast();
            if (!last.operation().equals(hold.debit().id()) || !last.box().equals(hold.box())) {
                throw new WorldFile.Fault("Conflicting series reservation");
            }
        }
    }

    static Album empty(UUID owner) { return new Album(owner, Starbridge.POOL, List.of(), null); }

    List<Starbridge> available() {
        var items = new ArrayList<>(Starbridge.ALL);
        int count = draws.size() % Starbridge.ALL.size();
        for (int i = draws.size() - count; i < draws.size(); i++) items.remove(draws.get(i).prize());
        return List.copyOf(items);
    }

    Draw previous(UUID id) {
        return draws.stream().filter(d -> d.operation().equals(id)).findFirst().orElse(null);
    }

    boolean used(UUID box) { return draws.stream().anyMatch(d -> d.box().equals(box)); }

    boolean decided() {
        return hold != null && !draws.isEmpty() && draws.getLast().operation().equals(hold.debit().id());
    }

    String receipt() {
        int size = draws.size() - (decided() ? 1 : 0);
        return size == 0 ? "" : draws.get(size - 1).operation().toString();
    }

    Album reserve(UUID box, InventoryCommit debit) {
        if (hold != null || used(box) || previous(debit.id()) != null) throw new WorldFile.Fault("Box already reserved");
        return new Album(owner, pool, draws, new Hold(box, debit));
    }

    Album decide(int index) {
        if (hold == null || decided()) throw new IllegalStateException("Draw not reserved");
        var prize = available().get(index);
        var next = new ArrayList<>(draws);
        next.add(new Draw(hold.debit().id(), hold.box(), prize, prize.car() ? Vehicle.Id.fresh() : null));
        return new Album(owner, pool, next, hold);
    }

    Album release(String playerReceipt) {
        if (hold == null) throw new IllegalStateException("No reservation");
        var next = new Album(owner, pool, draws, null);
        if (!next.receipt().equals(playerReceipt)) throw new WorldFile.Fault("Series receipt conflict");
        return next;
    }
}
