package VroomKit.garage;

import VroomKit.challenge.Discovery;
import VroomKit.challenge.Official;
import VroomKit.challenge.TrialStatus;
import VroomKit.challenge.TrialStatus.Alignment;
import VroomKit.challenge.TrialStatus.Finding;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import VroomKit.motion.Chassis.State;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class DiscoveryTest {
    @TempDir Path root;
    private final UUID player = UUID.randomUUID();

    private CourseRun run(Discovery prize, boolean pay) {
        return CourseRun.prepare(player, "minecraft:overworld", site(prize, 2), pay).activate();
    }

    private static TrialStatus complete(Discovery prize) {
        return new TrialStatus(Official.find(prize.stage, 1).manifest().checkpoints().size(), 20, TrialStatus.Hint.DRIVE);
    }

    @Test void confirmationSurvivesRestartAndEachEntitlementAndPaymentIsIdempotent() {
        for (var d : Discovery.values()) {
            var f = new WorldFile<>(root.resolve(d.ride.id + ".vk"), CourseRun.class);
            var status = complete(d);
            var checked = run(d, true).confirm(status, d);
            f.put(null, checked);
            var cleared = f.read().cleared();
            assertEquals(d, cleared.discovery());
            var ordinary = Parcel.course(cleared);
            var gift = Parcel.discovery(cleared);
            var empty = Inbox.Account.empty(player);
            assertThrows(WorldFile.Fault.class, () -> empty.grant(gift));
            var first = empty.grant(ordinary);
            assertEquals(gift, first.bonus(cleared));
            var posted = first.grant(gift);
            assertSame(posted, posted.grant(ordinary).grant(posted.bonus(cleared)));
            var batch = new InventoryCommit(UUID.randomUUID(), List.of(new InventoryCommit.Slot(5, d.ride.id, 0, 1)));
            var pending = posted.prepare(posted.revision(), gift.id(), batch);
            var file = new WorldFile<>(root.resolve(d.ride.id + "-account.vk"), Inbox.Account.class);
            file.put(null, pending);
            var received = file.read().finish(batch.id());
            assertSame(received, received.finish(batch.id()));
            assertEquals(0, received.discovered(d).remaining());
            assertEquals(ordinary.remaining(), received.get(ordinary.id()).remaining());
            var replay = run(d, true).confirm(status, d).cleared();
            var again = received.grant(Parcel.course(replay));
            assertEquals(3, again.parcels().size());
            assertNull(again.bonus(replay));
            assertThrows(WorldFile.Fault.class, () -> again.grant(Parcel.discovery(replay)));
            assertNull(empty.discovered(d));
            assertNull(Inbox.Account.empty(UUID.randomUUID()).discovered(d));
        }
    }

    @Test void practiceExitMissingConditionAndLegacySavesDoNotCreateAnEntitlement() {
        for (var prize : Discovery.values()) {
            var status = complete(prize);
            var active = run(prize, true);
            var legacy = active.confirm(status);
            var gson = new com.google.gson.GsonBuilder().serializeNulls().create();
            var data = gson.toJsonTree(legacy).getAsJsonObject();
            data.remove("discovery");
            assertEquals(legacy, gson.fromJson(data, CourseRun.class));
            assertThrows(IllegalStateException.class, () -> Parcel.discovery(legacy.cleared()));
            assertThrows(IllegalStateException.class, () -> Parcel.discovery(active.cleared()));
            var practice = run(prize, false).confirm(status, prize).cleared();
            assertNull(practice.discovery());
            assertThrows(IllegalStateException.class, () -> Parcel.discovery(practice));
            assertThrows(IllegalArgumentException.class, () -> active.confirm(status,
                    prize == Discovery.RIPPLE ? Discovery.VANE : Discovery.RIPPLE));
            var account = Inbox.Account.empty(player).grant(Parcel.course(legacy.cleared()));
            var eligible = run(prize, true).confirm(status, prize).cleared();
            assertNotNull(account.grant(Parcel.course(eligible)).bonus(eligible));
        }
    }

    private static CourseSite site(Discovery prize, int turns) {
        return new CourseSite(new BlockPos(-271, 67, 183), turns, Official.find(prize.stage, 1));
    }

    private static State at(CourseSite site, Discovery d, double offset, double side, double rise, double speed) {
        var tiles = site.layout().tiles();
        var spot = tiles.get(d.tile);
        var prev = tiles.get(d.tile - 1);
        int dx = spot.dx(prev), dz = spot.dz(prev);
        return new State(site.origin().getX() + spot.x() + .5 + offset * dx - side * dz,
                site.origin().getY() + StopLight.TOP + spot.low() + rise,
                site.origin().getZ() + spot.z() + .5 + offset * dz + side * dx,
                Math.atan2(dz, dx), speed, 0, true, site.car().tuning());
    }

    @Test void bridgeUsesTheInterpolatedCenterAtDeckHeightAndOnlyInTheForwardDirection() {
        var d = Discovery.RIPPLE;
        for (int turns = 0; turns < 4; turns++) {
            var site = site(d, turns);
            var a = at(site, d, -.05, .19, 0, 2);
            var b = at(site, d, .05, .17, 0, 2);
            var progress = new TrialProgress(site);
            progress.step(a, b, false);
            progress.step(b, a, true);
            progress.step(at(site, d, -.05, .191, 0, 2), b, true);
            progress.step(at(site, d, -.05, 0, -1, 2), at(site, d, .05, 0, -1, 2), true);
            progress.step(at(site, d, -.05, 0, 0, -2), at(site, d, .05, 0, 0, -2), true);
            progress.step(at(site, d, -1, 0, 0, 2), b, true);
            assertNull(progress.found());
            progress.step(a, b, true);
            assertEquals(d, progress.found());
            assertFalse(progress.finished());
            assertNull(new TrialProgress(site).found());
        }
    }

    @Test void gatehouseHelpIsRelativeToTheDriverAndNeverTurnsParkingIntoAnAutomaticHorn() {
        var d = Discovery.VANE;
        for (int turns = 0; turns < 4; turns++) {
            var site = site(d, turns);
            var progress = new TrialProgress(site);
            var middle = at(site, d, 0, 0, 0, 0);
            progress.step(middle, middle, true);
            assertEquals(Alignment.NONE, progress.status().alignment());
            progress.horn(at(site, d, -2, 0, 0, 0));
            assertEquals(Alignment.NONE, progress.status().alignment());
            assertFalse(progress.status().parking());
            progress.horn(at(site, d, -.46, 0, 0, 0));
            assertEquals(Alignment.FORWARD, progress.status().alignment());
            assertTrue(progress.status().parking());
            progress.horn(at(site, d, .26, 0, 0, 0));
            assertEquals(Alignment.BACK, progress.status().alignment());
            progress.horn(at(site, d, 0, .36, 0, 0));
            assertEquals(Alignment.LEFT, progress.status().alignment());
            progress.horn(at(site, d, 0, -.36, 0, 0));
            assertEquals(Alignment.RIGHT, progress.status().alignment());
            progress.horn(at(site, d, 0, 0, .03, 0));
            assertEquals(Alignment.LAND, progress.status().alignment());
            for (double speed : new double[]{.01, -.01}) {
                progress.horn(at(site, d, 0, 0, 0, speed));
                assertEquals(Alignment.STOP, progress.status().alignment());
            }
            progress.step(middle, middle, true);
            assertEquals(Alignment.HONK, progress.status().alignment());
            progress.waitForHorn(middle, 2);
            assertEquals(Alignment.WAIT, progress.status().alignment());
            progress.step(middle, middle, true);
            progress.step(middle, middle, true);
            assertEquals(Alignment.HONK, progress.status().alignment());
            assertNull(progress.found());
            progress.horn(middle);
            assertEquals(Discovery.VANE, progress.found());
            assertEquals(Finding.FIRST, progress.status().finding());
            assertEquals(Alignment.NONE, progress.status().alignment());
            assertFalse(progress.status().parking());
            var retry = progress.retry(site);
            assertFalse(retry.status().parking());
            assertNull(retry.found());
            assertEquals(Alignment.RETRY, retry.status().alignment());
            for (int i = 0; i < 70; i++) retry.step(middle, middle, true);
            assertEquals(new TrialStatus(0, 0, TrialStatus.Hint.DRIVE), retry.status());
        }
    }

    @Test void aLatchedClueReportsTheRightEntitlementAcrossRetriesAndRepeatedHorns() {
        for (var result : List.of(Finding.FIRST, Finding.PRACTICE, Finding.KNOWN, Finding.WAITING)) {
            var site = site(Discovery.VANE, 0);
            var parked = at(site, Discovery.VANE, 0, 0, 0, 0);
            var run = new TrialProgress(site, result);
            for (int i = 0; i < 2; i++) {
                assertFalse(run.status().discovered());
                run.horn(parked);
                run.horn(at(site, Discovery.VANE, .26, 0, 0, 0));
                assertEquals(result, run.status().finding());
                assertEquals(Alignment.NONE, run.status().alignment());
                run = run.retry(site);
            }
        }
    }

    @Test void theVaneRequiresAParkedCarAndOneHornInTheSameAttempt() {
        var d = Discovery.VANE;
        for (int turns = 0; turns < 4; turns++) {
            var site = site(d, turns);
            var progress = new TrialProgress(site);
            var parked = at(site, d, 0, 0, 0, 0);
            progress.horn(at(site, d, .42, 0, 0, 0));
            progress.horn(at(site, d, 0, 0, 1, 0));
            progress.horn(at(site, d, 0, 0, 0, .01));
            progress.step(parked, parked, true);
            assertNull(progress.found());
            progress.horn(parked);
            progress.horn(parked);
            assertEquals(d, progress.found());
            assertNull(new TrialProgress(site).found());
        }
    }
}
