package VroomKit.garage;

import VroomKit.challenge.Discovery;
import VroomKit.challenge.SeriesCars;
import VroomKit.challenge.Official;
import VroomKit.challenge.Starbridge;
import VroomKit.challenge.Track;
import VroomKit.workshop.Materials;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.item.ItemStack;

/** All entitlements derive from a frozen server manifest. A line includes its original quantity. */
record Parcel(UUID id, UUID owner, String source, int version, Vehicle.Id car, UUID box, List<Line> lines) {
    static final String SPROUT = "sprout", CASE = "starbridge_case";
    record Line(String item, int due, int received) {
        Line {
            if (item.isBlank() || due < 1 || due > 256 || received < 0 || received > due) {
                throw new IllegalArgumentException("Invalid award balance");
            }
        }
        int remaining() { return due - received; }
    }

    Parcel {
        Objects.requireNonNull(id);
        Objects.requireNonNull(owner);
        lines = List.copyOf(lines);
        var names = new HashSet<String>();
        for (var line : lines) if (!names.add(line.item())) throw new IllegalArgumentException("Duplicate award");
        var prizeRide = Discovery.forSource(source);
        if (source.equals(Starbridge.POOL)) {
            if (version != 1 || box != null || lines.size() != 1) throw new IllegalArgumentException("Invalid draw");
            var prize = Starbridge.from(lines.getFirst().item());
            if (prize.count != lines.getFirst().due() || prize.car() != (car != null)) {
                throw new IllegalArgumentException("Invalid series award");
            }
        } else if (prizeRide != null) {
            if (version != 1 || car != null || box != null
                    || !due(lines).equals(List.of(new Line(prizeRide.ride.id, 1, 0)))) {
                throw new IllegalArgumentException("Invalid discovery receipt");
            }
        } else if (car == null || box == null || !due(lines).equals(bill(Official.find(source, version).manifest()))) {
            throw new IllegalArgumentException("Unknown award");
        }
    }

    private static List<Line> due(List<Line> source) {
        return source.stream().map(line -> new Line(line.item(), line.due(), 0)).toList();
    }

    private static List<Line> bill(Official.Manifest manifest) {
        var result = new ArrayList<Line>();
        // Keep the first four lines in their original order for outstanding C01 receipts.
        for (var key : List.of(Track.Part.STRAIGHT, Track.Part.CORNER, Track.Part.LAUNCH, Track.Part.TRAY,
                Track.Part.SLOPE, Track.Part.BRIDGE, Track.Part.MEADOW, Track.Part.PLANTER, Track.Part.LAMP,
                Track.Part.WALL, Track.Part.ROOF, Track.Part.RIDGE)) {
            var count = manifest.parts().get(key);
            if (count != null) result.add(new Line(key.item, count, 0));
        }
        if (result.size() != manifest.parts().size()) throw new IllegalArgumentException("Unsupported course reward");
        result.add(new Line(manifest.vehicle().item, 1, 0));
        result.add(new Line(CASE, manifest.cases(), 0));
        return List.copyOf(result);
    }

    static Parcel course(CourseRun run) {
        if (!run.rewarding() || run.phase() != CourseRun.Phase.CLEARED) {
            throw new IllegalStateException("Challenge cannot pay");
        }
        var frozen = run.manifest();
        return new Parcel(run.id(), run.owner(), frozen.id(), frozen.version(), run.car(), run.box(), bill(frozen));
    }

    static Parcel discovery(CourseRun run) {
        var d = run.discovery();
        if (d == null || !run.rewarding() || run.phase() != CourseRun.Phase.CLEARED) {
            throw new IllegalStateException("No discovery to post");
        }
        return new Parcel(d.receipt(run.id()), run.owner(), d.source(), 1, null, null,
                List.of(new Line(d.ride.id, 1, 0)));
    }

    static Parcel series(UUID owner, Album.Draw draw) {
        var reward = draw.prize();
        return new Parcel(draw.operation(), owner, Starbridge.POOL, 1, draw.car(), null,
                List.of(new Line(reward.item, reward.count, 0)));
    }

    boolean sameGrant(Parcel other) {
        return id.equals(other.id) && owner.equals(other.owner) && source.equals(other.source) && version == other.version
                && Objects.equals(box, other.box) && Objects.equals(car, other.car) && due(lines).equals(due(other.lines));
    }

    int remaining() { return lines.stream().mapToInt(Line::remaining).sum(); }

    Line line(String item) {
        return lines.stream().filter(l -> l.item().equals(item)).findFirst()
                .orElseThrow(() -> new WorldFile.Fault("Unexpected award line"));
    }

    Parcel paid(InventoryCommit batch) {
        var updated = new ArrayList<>(lines);
        for (var slot : batch.slots()) {
            if (slot.replacement() != null) throw new WorldFile.Fault("Delivery cannot replace an item");
            int delta = slot.after() - slot.before();
            int index = lines.indexOf(line(slot.item()));
            var old = updated.get(index);
            if (delta < 1 || delta > old.remaining()) throw new WorldFile.Fault("Payment exceeds balance");
            updated.set(index, new Line(slot.item(), old.due(), old.received() + delta));
        }
        return new Parcel(id, owner, source, version, car, box, updated);
    }

    boolean isCar(String item) {
        return car != null && (source.equals(Starbridge.POOL)
                || item.equals(Official.find(source, version).manifest().vehicle().item));
    }

    Vehicle vehicle() {
        if (car == null) throw new IllegalStateException("No vehicle in parcel");
        if (source.equals(Starbridge.POOL)) {
            boolean comet = Starbridge.from(lines.getFirst().item()) == Starbridge.COMET;
            var model = comet ? SeriesCars.COMET : SeriesCars.PAPER_MOON;
            var paint = comet ? Vehicle.Paint.COBALT : Vehicle.Paint.IVORY;
            var body = new Vehicle.Spec("vroomkit:short", model.tires(), paint, model.body());
            return new Vehicle(car, owner, 2, Vehicle.State.BOXED, comet ? "彗尾号" : "纸月号", body, Optional.empty(),
                    Vehicle.Plate.EMPTY, comet ? Vehicle.Origin.COMET : Vehicle.Origin.PAPER_MOON);
        }
        var preset = Official.find(source, version).manifest().vehicle();
        var paint = Vehicle.Paint.valueOf(preset.model.paint().toUpperCase(java.util.Locale.ROOT));
        var spec = new Vehicle.Spec(preset.model.tuning(), paint, preset.model.body());
        return new Vehicle(car, owner, 2, Vehicle.State.BOXED, preset.name, spec, Optional.empty(),
                Vehicle.Plate.EMPTY, Vehicle.Origin.valueOf(preset.name()));
    }

    ItemStack stack(String item) {
        line(item);
        if (isCar(item)) return CarKit.boxed(vehicle());
        return switch (item) {
            case CASE -> SeriesCase.sealed(box);
            default -> Materials.stack(item);
        };
    }
}
