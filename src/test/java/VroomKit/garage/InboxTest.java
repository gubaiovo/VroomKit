package VroomKit.garage;

import VroomKit.challenge.Discovery;
import VroomKit.challenge.Official;
import VroomKit.challenge.Sprout;
import VroomKit.challenge.TrialStatus;
import VroomKit.garage.InventoryCommit.Slot;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class InboxTest {
    @TempDir Path root;
    private final UUID player = UUID.randomUUID();

    private CourseRun finish(boolean rewards) {
        var run = CourseRun.prepare(player, "minecraft:overworld", new CourseSite(BlockPos.ZERO, 1), rewards);
        return run.activate().confirm(new TrialStatus(2, 20, TrialStatus.Hint.DRIVE)).cleared();
    }

    private static InventoryCommit payment(Slot... slots) {
        return new InventoryCommit(UUID.randomUUID(), List.of(slots));
    }

    @Test void onlyAConfirmedOfficialRunCanPostTheWholeBill() {
        var run = finish(true);
        var parcel = Parcel.course(run);
        assertEquals(11, parcel.remaining());
        assertEquals(run.box(), parcel.box());
        assertEquals(run.car(), parcel.vehicle().id());
        assertEquals(Sprout.MINT_BUG, parcel.vehicle().spec().body());
        assertEquals(Vehicle.Origin.SPROUT, parcel.vehicle().origin());
        assertThrows(IllegalStateException.class, () -> Parcel.course(finish(false)));
        assertThrows(IllegalStateException.class, () -> Parcel.course(run.settled()));
        var first = Inbox.Account.empty(player).grant(parcel);
        assertSame(first, first.grant(Parcel.course(run)));
        var second = first.grant(Parcel.course(finish(true)));
        assertEquals(2, second.waiting().size());
        assertNotEquals(parcel.car(), second.waiting().getLast().car());
        assertNotEquals(parcel.box(), second.waiting().getLast().box());
        assertThrows(WorldFile.Fault.class, () -> Inbox.Account.empty(UUID.randomUUID()).grant(parcel));
        assertThrows(WorldFile.Fault.class, () -> first.grant(new Parcel(parcel.id(), player, parcel.source(),
                parcel.version(), parcel.car(), UUID.randomUUID(), parcel.lines())));
    }

    @Test void everyBundledCourseGrantsItsOwnVerifiedPiecesAndUnmodifiedLoanExactlyOnce() {
        for (var stage : VroomKit.challenge.Official.ALL) {
            var site = new CourseSite(BlockPos.ZERO, 2, stage);
            var run = CourseRun.prepare(player, "minecraft:overworld", site, true).activate();
            var manifest = stage.manifest();
            var status = new TrialStatus(manifest.checkpoints().size(), 20, TrialStatus.Hint.DRIVE);
            var grant = Parcel.course(run.confirm(status).cleared());
            assertEquals(manifest.count() + 2, grant.remaining());
            assertEquals(site.car(), GarageDialogs.appearance(grant.vehicle().spec()));
            assertEquals(run.car(), grant.vehicle().id());
            assertEquals(run.box(), grant.box());
            assertTrue(grant.isCar(manifest.vehicle().item));
            manifest.parts().forEach((part, amount) -> assertEquals(amount, grant.line(part.item).due()));
            var account = Inbox.Account.empty(player).grant(grant);
            assertSame(account, account.grant(grant));
            var file = new WorldFile<>(root.resolve(stage.key() + ".vk"), Inbox.Account.class);
            file.put(null, account);
            assertEquals(account, file.read());
            if (stage != VroomKit.challenge.Official.C01) {
                assertThrows(IllegalArgumentException.class, () -> new Parcel(grant.id(), player, "vroomkit:c01",
                        1, grant.car(), grant.box(), grant.lines()));
            }
        }
    }

    @Test void oneRunCanClaimBothReceiptsButNeverTheBonusOfAnotherWin() {
        for (var prize : Discovery.values()) {
            var stage = Official.find(prize.stage, 1);
            var site = new CourseSite(BlockPos.ZERO, 0, stage);
            var win = new TrialStatus(stage.manifest().checkpoints().size(), 20, TrialStatus.Hint.DRIVE);
            var first = CourseRun.prepare(player, "minecraft:overworld", site, true).activate().confirm(win, prize).cleared();
            var replay = CourseRun.prepare(player, "minecraft:overworld", site, true).activate().confirm(win, prize).cleared();
            var bill = Parcel.course(first);
            var gift = Parcel.discovery(first);
            var other = Parcel.course(replay);
            var account = Inbox.Account.empty(player).grant(bill).grant(gift).grant(other);
            var token = account.revision();
            assertFalse(account.received(prize));
            assertEquals(List.of(first.id(), replay.id()), account.waitingRuns());
            assertEquals(List.of(bill, gift), account.forClaim(token, first.id()));
            assertEquals(List.of(other), account.forClaim(token, replay.id()));
            assertTrue(account.forClaim(token, gift.id()).isEmpty());
            assertTrue(account.forClaim(token, UUID.randomUUID()).isEmpty());
            var slots = new java.util.ArrayList<Slot>();
            for (var line : bill.lines()) slots.add(new Slot(slots.size(), line.item(), 0, line.due()));
            var batch = new InventoryCommit(UUID.randomUUID(), slots);
            var pending = account.prepare(token, first.id(), batch);
            assertTrue(pending.forClaim(pending.revision(), first.id()).isEmpty());
            var paid = pending.finish(batch.id());
            assertTrue(paid.forClaim(token, first.id()).isEmpty());
            assertFalse(paid.received(prize));
            assertEquals(List.of(gift), paid.forClaim(paid.revision(), first.id()));
            assertEquals(List.of(first.id(), replay.id()), paid.waitingRuns());
            var last = payment(new Slot(5, prize.ride.id, 0, 1));
            var done = paid.prepare(paid.revision(), gift.id(), last).finish(last.id());
            assertTrue(done.received(prize));
            assertEquals(List.of(replay.id()), done.waitingRuns());
            assertTrue(done.forClaim(done.revision(), first.id()).isEmpty());
            assertNull(done.bonus(replay));
        }
    }

    @Test void aPartialPaymentAndBothReceiptsRoundTripWithoutExtraItems() {
        var p = Parcel.course(finish(true));
        var file = new WorldFile<>(root.resolve("account.vk"), Inbox.Account.class);
        var initial = Inbox.Account.empty(player).grant(p);
        file.put(null, initial);
        var batch = payment(new Slot(4, "straight", 62, 64), new Slot(9, "straight", 0, 1));
        var pending = initial.prepare(initial.revision(), p.id(), batch);
        file.put(initial, pending);
        assertEquals(pending, file.read());
        assertFalse(batch.isCommitted("", ""));
        assertTrue(batch.isCommitted("", batch.id().toString()));
        assertThrows(WorldFile.Fault.class, () -> batch.isCommitted("", UUID.randomUUID().toString()));
        var after = file.read().finish(batch.id());
        file.put(pending, after);
        assertEquals(after, file.read());
        assertSame(after, after.finish(batch.id()));
        assertSame(after, after.grant(p));
        assertEquals(2, after.get(p.id()).line("straight").remaining());
        assertEquals(8, after.get(p.id()).remaining());
        var rest = payment(new Slot(9, "straight", 1, 3), new Slot(0, "corner", 0, 2),
                new Slot(1, "launch", 0, 1), new Slot(2, "light_tray", 0, 1),
                new Slot(3, Parcel.SPROUT, 0, 1), new Slot(6, Parcel.CASE, 0, 1));
        assertThrows(WorldFile.Fault.class, () -> after.prepare(initial.revision(), p.id(), rest));
        var paid = after.prepare(after.revision(), p.id(), rest).finish(rest.id());
        assertTrue(paid.waiting().isEmpty());
        assertSame(paid, paid.grant(p));
        assertThrows(WorldFile.Fault.class, () -> paid.prepare(paid.revision(), p.id(), batch));
    }

    @Test void malformedAmountsAndRepeatedSlotsCannotSettle() {
        var p = Parcel.course(finish(true));
        assertThrows(WorldFile.Fault.class, () -> p.paid(payment(new Slot(0, "launch", 0, 2))));
        assertThrows(WorldFile.Fault.class, () -> p.paid(payment(new Slot(0, "corner", 2, 1))));
        assertThrows(WorldFile.Fault.class, () -> p.paid(payment(new Slot(0, "unknown", 0, 1))));
        assertThrows(IllegalArgumentException.class, () -> payment(new Slot(5, "straight", 1, 2),
                new Slot(5, "straight", 2, 3)));
    }

    @Test void receivingTwiceKeepsOneIdAndEditingDoesNotEraseTheFactoryRecord() {
        var g = new Garage(() -> {});
        var car = Parcel.course(finish(true)).vehicle();
        g.receive(car);
        g.receive(car);
        assertEquals(List.of(car), g.ownedBy(player));
        g.inscribe(player, car.id(), "夏天", new Vehicle.Plate("风", "你好"));
        g.edit(player, car.id(), "冬天", Vehicle.Paint.RED);
        assertThrows(WorldFile.Fault.class, () -> g.receive(car));
        var saved = GarageFormat.decode(GarageFormat.encode(g.snapshot())).cars().getFirst();
        assertEquals(car.id(), saved.id());
        assertEquals(car.origin(), saved.origin());
        assertEquals("冬天", saved.name());
        assertEquals("你好", saved.plate().note());
    }
}
