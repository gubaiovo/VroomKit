package VroomKit.garage;

import VroomKit.Handbook.Mode;
import VroomKit.challenge.CourseBook.End;
import VroomKit.challenge.Discovery;
import VroomKit.challenge.RewardReport;
import VroomKit.challenge.RewardReport.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The last attempt is pinned. A first discovery is a second receipt, never a second run. */
final class RewardHistory {
    private final Inbox.Account account;
    private final CourseRun latest;
    private final Mode mode;
    private final Album album;
    private final List<UUID> pages = new ArrayList<>();
    private final Map<UUID, Parcel> bills = new HashMap<>();
    private final Map<UUID, Integer> wins = new HashMap<>();
    private final Map<UUID, UUID> parents = new HashMap<>();
    private final Map<String, Parcel> gifts = new HashMap<>();
    private final List<UUID> waiting;

    RewardHistory(Inbox.Account account, CourseRun latest, Mode mode, Album album) {
        this.account = account;
        this.latest = latest;
        this.mode = mode;
        this.album = album;
        this.waiting = account.waitingRuns();
        if (latest != null) {
            if (!account.owner().equals(latest.owner())) throw new WorldFile.Fault("Wrong challenge owner");
            pages.add(latest.id());
        }
        // Number paid wins in ledger order. Practice, draws and gifts do not advance the counter.
        var counts = new HashMap<String, Integer>();
        for (var p : account.parcels()) {
            var prize = Discovery.forSource(p.source());
            if (prize != null) {
                parents.put(p.id(), account.runOf(p));
                gifts.put(prize.stage, p);
            } else {
                bills.put(p.id(), p);
                if (p.box() != null) wins.put(p.id(), counts.merge(p.source(), 1, Integer::sum));
            }
        }
        for (var p : account.parcels().reversed()) {
            if (bills.containsKey(p.id()) && (latest == null || !p.id().equals(latest.id()))) pages.add(p.id());
        }
    }

    RewardReport pending(int number) {
        return waiting.isEmpty() ? page(0, Notice.NONE)
                : select(waiting.get(Math.clamp(number, 0, waiting.size() - 1)), Notice.NONE);
    }

    RewardReport select(UUID id, Notice notice) {
        int index = pages.indexOf(parents.getOrDefault(id, id));
        return index < 0 ? page(0, Notice.STALE) : page(index, notice);
    }

    private Find finding(Parcel bill) {
        if (Discovery.forStage(bill.source()) == null) return Find.NONE;
        var gift = gifts.get(bill.source());
        if (gift == null) return Find.MISSED;
        var parent = parents.get(gift.id());
        if (parent.equals(bill.id())) return gift.remaining() == 0 ? Find.SENT : Find.WAITING;
        // A later win cannot retroactively change an earlier miss into a repeat.
        if (wins.get(parent) > wins.get(bill.id())) return Find.MISSED;
        return gift.remaining() == 0 ? Find.PRIOR : Find.PRIOR_WAITING;
    }

    private Row summary(UUID id) {
        var bill = bills.get(id);
        if (bill == null) {
            // Old practice saves only recorded that the projection was removed.
            boolean practice = !latest.rewarding() && (latest.end() == End.PRACTICED || latest.end() == End.UNKNOWN);
            return new Row(id, practice ? Kind.PRACTICE : Kind.INCOMPLETE, latest.manifest().id(), 0, 0, 0, Find.NONE);
        }
        var find = finding(bill);
        boolean course = bill.box() != null;
        int parts = bill.lines().stream().filter(line -> !bill.isCar(line.item()) && !line.item().equals(Parcel.CASE))
                .mapToInt(Parcel.Line::due).sum();
        return new Row(id, course ? Kind.PAID : Kind.DRAW, course ? bill.source() : "", wins.getOrDefault(id, 0),
                parts, bill.remaining() + (find == Find.WAITING ? 1 : 0), find);
    }

    RewardReport page(int number, Notice notice) {
        if (pages.isEmpty()) return RewardReport.empty(mode, Kind.EMPTY);
        if (latest != null) {
            var grant = bills.get(latest.id());
            boolean valid = latest.phase() == CourseRun.Phase.SETTLED
                    ? grant != null && latest.rewarding() && latest.box().equals(grant.box())
                        && latest.car().equals(grant.car()) && latest.manifest().id().equals(grant.source())
                    : latest.phase() == CourseRun.Phase.CANCELLED && grant == null;
            if (!valid) return RewardReport.empty(mode, Kind.REVIEW);
        }
        int index = Math.clamp(number, 0, pages.size() - 1);
        int start = index / RewardReport.WINDOW * RewardReport.WINDOW;
        var rows = pages.subList(start, Math.min(start + RewardReport.WINDOW, pages.size())).stream()
                .map(this::summary).toList();
        var row = rows.get(index - start);
        var id = row.id();
        int turns = latest != null && latest.id().equals(id) ? latest.turns() : 0;
        var grant = bills.get(id);
        if (grant == null) {
            return new RewardReport(mode, row.kind(), latest.end(), latest.rewarding(), row.stage(), turns, id,
                    account.revision(), index, pages.size(), waiting.size(), "", RewardReport.NONE, false, List.of(),
                    notice, RewardReport.NONE, rows);
        }
        var items = new ArrayList<Line>();
        for (var line : grant.lines()) {
            var type = grant.isCar(line.item()) ? Item.CAR : line.item().equals(Parcel.CASE) ? Item.BOX : Item.PART;
            items.add(new Line(type, line.item(), line.due(), line.received()));
        }
        var gift = gifts.get(grant.source());
        var first = gift == null ? RewardReport.NONE : parents.get(gift.id());
        if (id.equals(first) && gift != null) {
            var line = gift.lines().getFirst();
            items.add(new Line(Item.RIDE, line.item(), line.due(), line.received()));
        }
        boolean course = row.kind() == Kind.PAID;
        return new RewardReport(mode, row.kind(), End.UNKNOWN, course, row.stage(), turns, id, account.revision(),
                index, pages.size(), waiting.size(), grant.car() == null ? "" : grant.car().value(),
                course ? grant.box() : RewardReport.NONE, course && album.used(grant.box()), items, notice, first, rows);
    }
}
