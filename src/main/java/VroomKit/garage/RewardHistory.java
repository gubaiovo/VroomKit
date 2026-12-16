package VroomKit.garage;

import VroomKit.Handbook.Mode;
import VroomKit.challenge.CourseBook.End;
import VroomKit.challenge.Discovery;
import VroomKit.challenge.RewardReport;
import VroomKit.challenge.RewardReport.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The last attempt is pinned even if it paid nothing. Older rows come only from actual receipts. */
final class RewardHistory {
    private final Inbox.Account account;
    private final CourseRun latest;
    private final Mode mode;
    private final Album album;
    private final List<UUID> pages = new ArrayList<>();

    RewardHistory(Inbox.Account account, CourseRun latest, Mode mode, Album album) {
        this.account = account;
        this.latest = latest;
        this.mode = mode;
        this.album = album;
        if (latest != null) {
            if (!account.owner().equals(latest.owner())) throw new WorldFile.Fault("Wrong challenge owner");
            pages.add(latest.id());
        }
        for (var p : account.parcels().reversed()) {
            if (latest == null || !p.id().equals(latest.id())) pages.add(p.id());
        }
    }

    RewardReport pending(int number) {
        var waiting = account.waiting();
        return waiting.isEmpty() ? page(0, Notice.NONE)
                : select(waiting.get(Math.clamp(number, 0, waiting.size() - 1)).id(), Notice.NONE);
    }

    RewardReport select(UUID id, Notice notice) {
        int index = pages.indexOf(id);
        return index < 0 ? page(0, Notice.STALE) : page(index, notice);
    }

    RewardReport page(int number, Notice notice) {
        if (pages.isEmpty()) return RewardReport.empty(mode, Kind.EMPTY);
        int index = Math.clamp(number, 0, pages.size() - 1);
        var id = pages.get(index);
        boolean recent = latest != null && latest.id().equals(id);
        var grant = account.parcels().stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
        int waiting = account.waiting().size();
        int turns = recent ? latest.turns() : 0;
        if (recent && latest.phase() != CourseRun.Phase.SETTLED) {
            if (grant != null || latest.phase() != CourseRun.Phase.CANCELLED) {
                return RewardReport.empty(mode, Kind.REVIEW);
            }
            // Old practice saves only recorded that the projection was removed.
            boolean practice = !latest.rewarding() && (latest.end() == End.PRACTICED || latest.end() == End.UNKNOWN);
            return new RewardReport(mode, practice ? Kind.PRACTICE : Kind.INCOMPLETE, latest.end(),
                    latest.rewarding(), latest.manifest().id(), turns, id, account.revision(), index, pages.size(),
                    waiting, "", RewardReport.NONE, false, List.of(), notice, RewardReport.NONE);
        }
        if (grant == null || recent && (!latest.rewarding() || !latest.box().equals(grant.box())
                || !latest.car().equals(grant.car()) || !latest.manifest().id().equals(grant.source()))) {
            return RewardReport.empty(mode, Kind.REVIEW);
        }
        boolean course = grant.box() != null;
        var prize = Discovery.forSource(grant.source());
        var related = RewardReport.NONE;
        if (prize != null) {
            related = account.parcels().stream().filter(p -> p.source().equals(prize.stage)
                    && prize.receipt(p.id()).equals(id)).findFirst().orElseThrow().id();
        } else if (course) {
            var possible = Discovery.forStage(grant.source());
            var find = possible == null ? null : account.discovered(possible);
            if (find != null && possible.receipt(grant.id()).equals(find.id())) related = find.id();
        }
        var items = grant.lines().stream().map(line -> {
            var type = prize != null ? Item.RIDE : grant.isCar(line.item()) ? Item.CAR
                    : line.item().equals(Parcel.CASE) ? Item.BOX : Item.PART;
            return new Line(type, line.item(), line.due(), line.received());
        }).toList();
        var kind = prize != null ? Kind.DISCOVERY : course ? Kind.PAID : Kind.DRAW;
        return new RewardReport(mode, kind, End.UNKNOWN, course || prize != null,
                prize != null ? prize.stage : course ? grant.source() : "", turns, id, account.revision(), index, pages.size(), waiting,
                grant.car() == null ? "" : grant.car().value(), course ? grant.box() : RewardReport.NONE,
                course && album.used(grant.box()), items, notice, related);
    }
}
