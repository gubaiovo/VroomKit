package VroomKit.garage;

import VroomKit.Handbook;
import VroomKit.Handbook.Mode;
import VroomKit.challenge.CourseBook.End;
import VroomKit.challenge.Discovery;
import VroomKit.challenge.LocalWork;
import VroomKit.challenge.Official;
import VroomKit.challenge.SiteParts;
import VroomKit.challenge.RewardReport;
import VroomKit.challenge.RewardReport.*;
import VroomKit.challenge.Starbridge;
import VroomKit.challenge.Studio;
import VroomKit.challenge.TrialStatus;
import VroomKit.garage.InventoryCommit.Slot;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RewardHistoryTest {
    private final UUID owner = UUID.randomUUID();
    private final Inbox.Account empty = Inbox.Account.empty(owner);
    private final Album album = Album.empty(owner);

    private CourseRun run(Official stage, boolean survival) {
        return CourseRun.prepare(owner, "minecraft:overworld", new CourseSite(BlockPos.ZERO, 3, stage), survival).activate();
    }

    private CourseRun finish(Official stage, boolean survival) {
        var status = new TrialStatus(stage.manifest().checkpoints().size(), 20, TrialStatus.Hint.DRIVE);
        return run(stage, survival).confirm(status).cleared();
    }

    private RewardReport check(RewardReport view) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
        try {
            var menu = new Handbook("0.1.0", view);
            Handbook.CODEC.encode(buf, menu);
            assertEquals(menu, Handbook.CODEC.decode(buf));
            assertFalse(buf.isReadable());
        } finally {
            buf.release();
        }
        return view;
    }

    @Test void eachRunShowsItsOwnBalancesAndTheFirstDiscoveryWithoutChangingTheBill() {
        for (var d : Discovery.values()) {
            var stage = Official.find(d.stage, 1);
            var complete = new TrialStatus(stage.manifest().checkpoints().size(), 20, TrialStatus.Hint.DRIVE);
            var run = run(stage, true).confirm(complete, d).cleared();
            var plain = Parcel.course(run);
            var extra = Parcel.discovery(run);
            var account = empty.grant(plain).grant(extra);
            var history = new RewardHistory(account, run.settled(), Mode.SURVIVAL, album);
            var result = check(history.page(0, Notice.FINISH));
            assertEquals(Kind.PAID, result.kind());
            assertEquals(plain.id(), result.firstRun());
            assertEquals(Find.WAITING, result.find());
            assertEquals(1, result.rows().size());
            assertEquals(result.remaining(), result.rows().getFirst().left());
            assertEquals(1, result.total());
            assertEquals(stage.manifest().count(), result.due(Item.PART));
            assertEquals(1, result.due(Item.CAR));
            assertEquals(1, result.due(Item.BOX));
            assertEquals(1, result.due(Item.RIDE));
            var first = check(history.select(extra.id(), Notice.NONE));
            assertEquals(plain.id(), first.id());
            assertEquals(1, first.left(Item.RIDE));
            assertEquals(stage.manifest().count(), first.due(Item.PART));
            assertEquals(1, first.waiting());
            var payment = new InventoryCommit(UUID.randomUUID(), List.of(new Slot(3, d.ride.id, 0, 1)));
            var paid = account.prepare(account.revision(), extra.id(), payment).finish(payment.id());
            var replay = run(stage, true).confirm(complete, d).cleared();
            var next = paid.grant(Parcel.course(replay));
            assertNull(next.bonus(replay));
            var again = new RewardHistory(next, replay.settled(), Mode.SURVIVAL, album);
            var latest = check(again.page(0, Notice.FINISH));
            assertEquals(plain.id(), latest.firstRun());
            assertEquals(Find.PRIOR, latest.find());
            assertEquals(0, latest.due(Item.RIDE));
            assertTrue(check(again.select(extra.id(), Notice.NONE)).delivered(Item.RIDE));
            assertEquals(Find.SENT, check(again.select(plain.id(), Notice.NONE)).find());
            assertEquals(Find.PRIOR_WAITING, new RewardHistory(account.grant(Parcel.course(replay)),
                    replay.settled(), Mode.SURVIVAL, album).page(0, Notice.FINISH).find());
        }
    }

    @Test void fourWinsAndFiveReceiptsStayFourRowsEvenAfterAnUpgrade() {
        var c02 = Official.find(Discovery.RIPPLE.stage, 1);
        var c03 = Official.find(Discovery.VANE.stage, 1);
        var boat = run(c02, true).confirm(new TrialStatus(c02.manifest().checkpoints().size(), 20,
                TrialStatus.Hint.DRIVE), Discovery.RIPPLE).cleared();
        var last = finish(c03, true);
        var account = empty.grant(Parcel.course(finish(Official.C01, true))).grant(Parcel.course(boat))
                .grant(Parcel.discovery(boat)).grant(Parcel.course(finish(c03, true))).grant(Parcel.course(last));
        var history = new RewardHistory(account, last.settled(), Mode.SURVIVAL, album);
        var view = check(history.page(0, Notice.NONE));
        assertEquals(4, view.total());
        assertEquals(4, view.waiting());
        assertEquals(Find.MISSED, view.find());
        assertEquals(0, view.due(Item.RIDE));
        assertEquals(315, view.rows().stream().mapToInt(Row::parts).sum());
        assertEquals(List.of(2, 1, 1, 1), view.rows().stream().map(Row::win).toList());
        assertEquals(List.of(Find.MISSED, Find.MISSED, Find.WAITING, Find.NONE),
                view.rows().stream().map(Row::find).toList());
        var original = check(history.select(boat.id(), Notice.NONE));
        assertEquals(2, original.index());
        assertEquals(35, original.remaining());
        assertEquals(boat.id(), history.pending(1).id());
        assertEquals(last.id(), history.pending(3).id());

        var plane = run(c03, true).confirm(new TrialStatus(c03.manifest().checkpoints().size(), 20,
                TrialStatus.Hint.DRIVE), Discovery.VANE).cleared();
        var added = account.grant(Parcel.course(plane)).grant(Parcel.discovery(plane));
        var next = new RewardHistory(added, plane.settled(), Mode.SURVIVAL, album);
        var earlier = check(next.select(last.id(), Notice.NONE));
        assertEquals(Find.MISSED, earlier.find());
        assertEquals(plane.id(), earlier.firstRun());
        assertEquals(0, earlier.due(Item.RIDE));
        assertEquals(RewardReport.WINDOW, earlier.rows().size());
        assertEquals(1, check(next.page(4, Notice.NONE)).rows().size());
        assertEquals(3, next.page(0, Notice.NONE).rows().getFirst().win());
        assertEquals(5, next.page(0, Notice.NONE).total());
    }

    @Test void homePreservesTheSelectedRoadTicketAndRemainingPiecesAlongsideTheLastAttempt() {
        var stage = Official.find("vroomkit:c03", 1);
        var plan = LocalWork.example(stage);
        var track = ((LocalWork.Road) plan.design()).track();
        var fitted = SiteParts.EMPTY.set(track, 37, track.part(37));
        var road = new Studio(UUID.randomUUID(), Studio.Tab.SHELF, 1, 2, List.of(), Studio.Mode.DETAIL,
                plan.json(), false, false, java.util.Map.of("straight", 45), false, "",
                new Studio.Addition(new BlockPos(-12, 60, 23), 3, fitted, true), null, null);
        var view = new RewardHistory(empty, finish(stage, false), Mode.SURVIVAL, album).pending(0);
        var menu = new Handbook("0.1.0", view, road);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
        try {
            Handbook.CODEC.encode(buf, menu);
            assertEquals(menu, Handbook.CODEC.decode(buf));
            assertFalse(buf.isReadable());
        } finally {
            buf.release();
        }
    }

    @Test void noHistoryPracticeAndUnfinishedAreDifferentEvenAfterAModeChange() {
        assertEquals(Kind.EMPTY, check(new RewardHistory(empty, null, Mode.SURVIVAL, album).pending(0)).kind());
        for (var stage : Official.ALL) {
            var practice = finish(stage, false);
            var view = check(new RewardHistory(empty, practice, Mode.SURVIVAL, album).pending(0));
            assertEquals(Kind.PRACTICE, view.kind());
            assertEquals(End.PRACTICED, view.end());
            assertFalse(view.survival());
            assertEquals(Mode.SURVIVAL, view.mode());
            assertEquals(0, view.remaining());
            assertEquals(3, view.turns());
            assertEquals(stage, view.course());
            assertThrows(IllegalStateException.class, () -> Parcel.course(practice));
            for (boolean paid : new boolean[]{true, false}) {
                var stopped = run(stage, paid).cleared(End.LEFT);
                var page = check(new RewardHistory(empty, stopped, Mode.SURVIVAL, album).pending(0));
                assertEquals(Kind.INCOMPLETE, page.kind());
                assertEquals(End.LEFT, page.end());
                assertTrue(page.lines().isEmpty());
            }
        }
    }

    @Test void interruptedPostingAndAMissingReceiptNeverLookDelivered() {
        var session = finish(Official.C01, true);
        for (var run : List.of(session, session.settled())) {
            assertEquals(Kind.REVIEW, check(new RewardHistory(empty, run, Mode.SURVIVAL, album).pending(0)).kind());
        }
    }

    private static Inbox.Account pay(Inbox.Account before, UUID id, List<Slot> slots) {
        var batch = new InventoryCommit(UUID.randomUUID(), slots);
        return before.prepare(before.revision(), id, batch).finish(batch.id());
    }

    @Test void fullPartialAndPaidAmountsAreActualReceiptsIncludingCarsAndCases() {
        for (var stage : Official.ALL) {
            var cleared = finish(stage, true);
            var grant = Parcel.course(cleared);
            var latest = cleared.settled();
            var first = empty.grant(grant);
            int count = stage.manifest().count();
            var full = check(new RewardHistory(first, latest, Mode.SURVIVAL, album).pending(0));
            assertEquals(count, full.left(Item.PART));
            assertEquals(1, full.left(Item.CAR));
            assertEquals(1, full.left(Item.BOX));
            var partial = pay(first, latest.id(), List.of(new Slot(1, "straight", 0, 2)));
            var left = check(new RewardHistory(partial, latest, Mode.SURVIVAL, album).pending(0));
            assertEquals(count - 2, left.left(Item.PART));
            assertEquals(count, left.remaining());
            assertEquals(latest.box(), left.box());
            assertEquals(latest.car().value(), left.car());
            assertFalse(left.delivered(Item.CAR));
            var slots = new ArrayList<Slot>();
            for (var item : partial.get(grant.id()).lines()) {
                slots.add(new Slot(slots.size(), item.item(), 0, item.remaining()));
            }
            var paid = pay(partial, latest.id(), slots);
            var history = new RewardHistory(paid, latest, Mode.PRACTICE, album);
            var done = check(history.pending(0));
            assertEquals(0, done.waiting());
            assertEquals(0, done.remaining());
            assertTrue(done.delivered(Item.CAR));
            assertTrue(done.delivered(Item.BOX));
            assertEquals(done, history.select(latest.id(), Notice.NONE));
            assertSame(paid, paid.grant(grant));
            assertEquals(1, done.total());
        }
    }

    @Test void aNewPracticeRunCannotHideOlderPendingPartsOrMixUpTwoIdenticalCases() {
        var a = Parcel.course(finish(Official.C01, true));
        var b = Parcel.course(finish(Official.C01, true));
        var draw = new Album.Draw(UUID.randomUUID(), b.box(), Starbridge.STAR_LAMP, null);
        var opened = new Album(owner, Starbridge.POOL, List.of(draw), null);
        var account = pay(empty.grant(a).grant(b), b.id(), List.of(new Slot(0, Parcel.CASE, 0, 1)));
        var history = new RewardHistory(account.grant(Parcel.series(owner, draw)), finish(Official.C01, false),
                Mode.PRACTICE, opened);
        assertEquals(Kind.PRACTICE, history.page(0, Notice.NONE).kind());
        assertEquals(Kind.DRAW, check(history.page(1, Notice.NONE)).kind());
        assertEquals(a.id(), history.pending(0).id());
        assertFalse(history.select(a.id(), Notice.NONE).opened());
        assertTrue(check(history.select(b.id(), Notice.NONE)).opened());
        assertEquals(Notice.STALE, history.select(UUID.randomUUID(), Notice.NONE).notice());
        assertEquals(4, history.page(0, Notice.NONE).total());
    }
}
