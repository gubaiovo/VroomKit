package VroomKit.garage;

import VroomKit.challenge.Sprout;
import VroomKit.challenge.Track;
import VroomKit.motion.Tires;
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
        if (!source.equals("vroomkit:c01") || version != 1 || car == null || box == null
                || !due(lines).equals(due(bill(VroomKit.challenge.Official.C01.manifest().parts())))) {
            throw new IllegalArgumentException("Unknown award");
        }
    }

    private static List<Line> due(List<Line> source) {
        return source.stream().map(line -> new Line(line.item(), line.due(), 0)).toList();
    }

    private static List<Line> bill(java.util.Map<Track.Part, Integer> parts) {
        var result = new ArrayList<Line>();
        for (var key : List.of(Track.Part.STRAIGHT, Track.Part.CORNER, Track.Part.LAUNCH, Track.Part.TRAY)) {
            result.add(new Line(key.id.substring("vroomkit:".length()), parts.get(key), 0));
        }
        result.add(new Line(SPROUT, 1, 0));
        result.add(new Line(CASE, 1, 0));
        return result;
    }

    static Parcel course(CourseRun run) {
        if (!run.rewarding() || run.phase() != CourseRun.Phase.CLEARED) {
            throw new IllegalStateException("Challenge cannot pay");
        }
        var frozen = run.manifest();
        return new Parcel(run.id(), run.owner(), frozen.id(), frozen.version(), run.car(), run.box(), bill(frozen.parts()));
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
            int delta = slot.after() - slot.before();
            int index = lines.indexOf(line(slot.item()));
            var old = updated.get(index);
            if (delta < 1 || delta > old.remaining()) throw new WorldFile.Fault("Payment exceeds balance");
            updated.set(index, new Line(slot.item(), old.due(), old.received() + delta));
        }
        return new Parcel(id, owner, source, version, car, box, updated);
    }

    Vehicle vehicle() {
        var spec = new Vehicle.Spec("vroomkit:short", Tires.ROAD, Vehicle.Paint.MINT, Sprout.MINT_BUG);
        return new Vehicle(car, owner, 2, Vehicle.State.BOXED, "豆芽号", spec, Optional.empty(),
                Vehicle.Plate.EMPTY, Vehicle.Origin.SPROUT);
    }

    ItemStack stack(String item) {
        line(item);
        return switch (item) {
            case SPROUT -> CarKit.boxed(vehicle());
            case CASE -> SeriesCase.sealed(box);
            default -> Materials.stack(item);
        };
    }
}
