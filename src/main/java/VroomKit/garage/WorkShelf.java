package VroomKit.garage;

import VroomKit.challenge.LocalWork;
import VroomKit.challenge.LocalWork.Key;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Local authorship is an attribute of the save, never read from an exported file. */
record WorkShelf(UUID owner, List<Entry> entries) {
    enum Match { NEW, SAME, CONFLICT }
    enum Source { ORIGINAL, LINKED, UNVERIFIED }

    record Entry(Key key, boolean local, String json) {
        Entry {
            if (!LocalWork.read(json).key().equals(key)) throw new IllegalArgumentException("Wrong blueprint key");
        }
        LocalWork work() { return LocalWork.read(json); }
    }

    WorkShelf {
        Objects.requireNonNull(owner);
        entries = List.copyOf(entries);
        var seen = new HashSet<Key>();
        for (var entry : entries) if (!seen.add(entry.key)) throw new IllegalArgumentException("Duplicate revision");
    }

    static WorkShelf empty(UUID owner) { return new WorkShelf(owner, List.of()); }

    Entry find(Key key) {
        return entries.stream().filter(e -> e.key.equals(key)).findFirst().orElse(null);
    }

    Source source(LocalWork work) {
        if (work.parent() == null) return Source.ORIGINAL;
        var parent = find(work.parent().key());
        return parent != null && parent.work().credit().equals(work.parent().credit()) ? Source.LINKED : Source.UNVERIFIED;
    }

    boolean canRevise(LocalWork work) {
        var entry = find(work.key());
        return entry != null && entry.local && work.key().revision() < Integer.MAX_VALUE && entry.work().equals(work)
                && entries.stream().noneMatch(e -> e.key.workId().equals(work.key().workId())
                        && e.key.revision() > work.key().revision());
    }

    Match match(LocalWork work) {
        var entry = find(work.key());
        if (entry == null) return Match.NEW;
        return work.equals(entry.work()) ? Match.SAME : Match.CONFLICT;
    }

    WorkShelf accept(LocalWork incoming) { return add(incoming, false); }

    WorkShelf create(LocalWork draft) {
        if (draft.key().revision() != 1 || entries.stream().anyMatch(e -> e.key.workId().equals(draft.key().workId()))) {
            throw new IllegalArgumentException("Expected a new local work");
        }
        return add(draft, true);
    }

    WorkShelf revise(LocalWork base, LocalWork next) {
        if (!canRevise(base) || !next.key().workId().equals(base.key().workId())
                || next.key().revision() != base.key().revision() + 1 || !Objects.equals(base.parent(), next.parent())
                || !base.design().kind().equals(next.design().kind())) throw new IllegalArgumentException("Fork required");
        return add(next, true);
    }

    private WorkShelf add(LocalWork work, boolean local) {
        switch (match(work)) {
            case SAME -> { return this; }
            case CONFLICT -> throw new IllegalArgumentException("Conflicting work ID and revision");
            default -> {}
        }
        var next = new ArrayList<>(entries);
        next.add(new Entry(work.key(), local, work.json()));
        return new WorkShelf(owner, next);
    }
}
