package VroomKit.garage;

import VroomKit.challenge.CourseBook.End;
import VroomKit.challenge.Discovery;
import VroomKit.challenge.Official;
import VroomKit.challenge.TrialStatus;
import java.util.Objects;
import java.util.UUID;

/** Frozen before adding the single unsaved display. The road is a projection owned by this run. */
record CourseRun(UUID id, UUID owner, Vehicle.Id car, UUID box, String dimension, int x, int y, int z,
                 int turns, Official.Manifest manifest, boolean rewarding, Phase phase, End end, Discovery discovery) {
    enum Phase { PREPARING, ACTIVE, CONFIRMED, CLEARED, SETTLED, CANCELLED }

    CourseRun {
        Objects.requireNonNull(id);
        Objects.requireNonNull(owner);
        Objects.requireNonNull(car);
        Objects.requireNonNull(box);
        Objects.requireNonNull(phase);
        if (end == null) end = End.UNKNOWN; // Earlier saves did not distinguish a practice finish from an exit.
        if (end == End.PRACTICED && (rewarding || phase != Phase.CANCELLED && phase != Phase.ACTIVE)
                || end != End.UNKNOWN && end != End.PRACTICED && phase != Phase.CANCELLED) {
            throw new IllegalArgumentException("Invalid challenge outcome");
        }
        if (discovery != null && (!rewarding || !manifest.id().equals(discovery.stage)
                || phase != Phase.CONFIRMED && phase != Phase.CLEARED && phase != Phase.SETTLED)) {
            throw new IllegalArgumentException("Discovery without an eligible finish");
        }
        if (id.equals(box) || dimension.isBlank() || turns < 0 || turns > 3
                || !Official.find(manifest.id(), manifest.version()).manifest().equals(manifest)) {
            throw new IllegalArgumentException("Unrecognized challenge snapshot");
        }
    }

    static CourseRun prepare(UUID owner, String dimension, CourseSite site, boolean rewarding) {
        var at = site.origin();
        return new CourseRun(UUID.randomUUID(), owner, Vehicle.Id.fresh(), UUID.randomUUID(),
                dimension, at.getX(), at.getY(), at.getZ(), site.turns(), site.stage().manifest(),
                rewarding, Phase.PREPARING, End.UNKNOWN, null);
    }

    private CourseRun at(Phase next) {
        return at(next, end);
    }

    private CourseRun at(Phase next, End result) {
        return new CourseRun(id, owner, car, box, dimension, x, y, z, turns, manifest, rewarding, next, result, discovery);
    }

    CourseRun activate() {
        if (phase != Phase.PREPARING) throw new IllegalStateException("Not placing a course");
        return at(Phase.ACTIVE);
    }

    CourseRun confirm(TrialStatus status) { return confirm(status, null); }

    CourseRun confirm(TrialStatus status, Discovery found) {
        if (phase == Phase.CONFIRMED) return this;
        if (phase != Phase.ACTIVE || !status.finished() || status.passed() != manifest.checkpoints().size()) {
            throw new IllegalStateException("No verified finish");
        }
        if (!rewarding) return at(Phase.ACTIVE, End.PRACTICED);
        return new CourseRun(id, owner, car, box, dimension, x, y, z, turns, manifest, true,
                Phase.CONFIRMED, End.UNKNOWN, found);
    }

    // After a restart there can be neither a saved display nor a projected road. In particular
    // there is no reason to load a chunk, restore a block snapshot, or remove a nearby entity.
    CourseRun cleared() { return cleared(End.INTERRUPTED); }

    CourseRun cleared(End reason) {
        if (reason == End.PRACTICED || reason == End.UNKNOWN) throw new IllegalArgumentException("Invalid exit");
        return switch (phase) {
            case PREPARING, ACTIVE -> at(Phase.CANCELLED, end == End.PRACTICED ? end : reason);
            case CONFIRMED -> at(Phase.CLEARED);
            default -> this;
        };
    }

    CourseRun settled() {
        if (!rewarding || phase != Phase.CLEARED) throw new IllegalStateException("Site not cleared");
        return at(Phase.SETTLED);
    }

    boolean terminal() { return phase == Phase.SETTLED || phase == Phase.CANCELLED; }
}
