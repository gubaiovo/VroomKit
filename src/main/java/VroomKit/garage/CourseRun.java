package VroomKit.garage;

import VroomKit.challenge.Official;
import VroomKit.challenge.TrialStatus;
import java.util.Objects;
import java.util.UUID;

/** Frozen before adding the single unsaved display. The road is a projection owned by this run. */
record CourseRun(UUID id, UUID owner, Vehicle.Id car, UUID box, String dimension, int x, int y, int z,
                 int turns, Official.Manifest manifest, boolean rewarding, Phase phase) {
    enum Phase { PREPARING, ACTIVE, CONFIRMED, CLEARED, SETTLED, CANCELLED }

    CourseRun {
        Objects.requireNonNull(id);
        Objects.requireNonNull(owner);
        Objects.requireNonNull(car);
        Objects.requireNonNull(box);
        Objects.requireNonNull(phase);
        if (id.equals(box) || dimension.isBlank() || turns < 0 || turns > 3
                || !Official.find(manifest.id(), manifest.version()).manifest().equals(manifest)) {
            throw new IllegalArgumentException("Unrecognized challenge snapshot");
        }
    }

    static CourseRun prepare(UUID owner, String dimension, CourseSite site, boolean rewarding) {
        var at = site.origin();
        return new CourseRun(UUID.randomUUID(), owner, Vehicle.Id.fresh(), UUID.randomUUID(),
                dimension, at.getX(), at.getY(), at.getZ(), site.turns(), site.stage().manifest(),
                rewarding, Phase.PREPARING);
    }

    private CourseRun at(Phase next) {
        return new CourseRun(id, owner, car, box, dimension, x, y, z, turns, manifest, rewarding, next);
    }

    CourseRun activate() {
        if (phase != Phase.PREPARING) throw new IllegalStateException("Not placing a course");
        return at(Phase.ACTIVE);
    }

    CourseRun confirm(TrialStatus status) {
        if (phase == Phase.CONFIRMED) return this;
        if (phase != Phase.ACTIVE || !status.finished() || status.passed() != manifest.checkpoints().size()) {
            throw new IllegalStateException("No verified finish");
        }
        return at(Phase.CONFIRMED);
    }

    // After a restart there can be neither a saved display nor a projected road. In particular
    // there is no reason to load a chunk, restore a block snapshot, or remove a nearby entity.
    CourseRun cleared() {
        return switch (phase) {
            case PREPARING, ACTIVE -> at(Phase.CANCELLED);
            case CONFIRMED -> at(Phase.CLEARED);
            default -> this;
        };
    }

    CourseRun settled() {
        if (phase != Phase.CLEARED) throw new IllegalStateException("Site not cleared");
        return at(Phase.SETTLED);
    }

    boolean terminal() { return phase == Phase.SETTLED || phase == Phase.CANCELLED; }
}
