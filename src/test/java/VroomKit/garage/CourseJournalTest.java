package VroomKit.garage;

import VroomKit.challenge.CourseBook.End;
import VroomKit.challenge.TrialStatus;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;
import static VroomKit.garage.CourseRun.Phase.*;

class CourseJournalTest {
    @TempDir Path root;
    private final UUID driver = UUID.randomUUID();
    private final TrialStatus finished = new TrialStatus(2, 20, TrialStatus.Hint.DRIVE);

    private WorldFile<CourseRun> file() {
        return new WorldFile<>(root.resolve("data/vroomkit/challenge.vk"), CourseRun.class);
    }

    private CourseRun start(boolean rewards) {
        return CourseRun.prepare(driver, "minecraft:overworld", new CourseSite(new BlockPos(-4, 64, -2), 3), rewards);
    }

    @Test void aCrashDuringPlacementOrDrivingCancelsOnlyTheUnfinishedRun() {
        var journal = new CourseJournal(file());
        assertNull(journal.current());
        var first = start(true);
        journal.prepare(first);
        var reboot = new CourseJournal(file());
        assertEquals(first, reboot.current());
        reboot.clear();
        assertEquals(CANCELLED, file().read().phase());
        var next = start(true);
        assertNotEquals(first.id(), next.id());
        assertNotEquals(first.car(), next.car());
        assertNotEquals(first.box(), next.box());
        reboot.prepare(next);
        reboot.activate();
        assertThrows(WorldFile.Fault.class, journal::clear);
        assertThrows(WorldFile.Fault.class, () -> reboot.prepare(start(true)));
        new CourseJournal(file()).clear();
        assertEquals(next.activate().cleared(), file().read());
    }

    @Test void confirmedRunSurvivesBothSidesOfCleanupWithFrozenIdentityAndBill() {
        var journal = new CourseJournal(file());
        var run = start(true);
        journal.prepare(run);
        assertThrows(IllegalStateException.class, () -> journal.confirm(finished));
        journal.activate();
        assertThrows(IllegalStateException.class, () -> journal.confirm(new TrialStatus(1, 20, TrialStatus.Hint.ORDER)));
        assertThrows(IllegalStateException.class, () -> journal.confirm(new TrialStatus(2, 19, TrialStatus.Hint.DRIVE)));
        assertEquals(ACTIVE, file().read().phase());
        journal.confirm(finished);
        journal.confirm(finished);
        assertEquals(CONFIRMED, file().read().phase());
        new CourseJournal(file()).clear();
        new CourseJournal(file()).clear();
        var pending = file().read();
        assertEquals(CLEARED, pending.phase());
        assertEquals(run.car(), pending.car());
        assertEquals(run.id(), pending.id());
        assertEquals(run.box(), pending.box());
        assertEquals(9, pending.manifest().parts().values().stream().mapToInt(Integer::intValue).sum());
        assertThrows(WorldFile.Fault.class, () -> new CourseJournal(file()).prepare(start(true)));
        assertTrue(pending.settled().terminal());
    }

    @Test void aLegacyFlatSnapshotStillResolvesToTheExactC01Manifest() {
        var run = start(true).activate().confirm(finished);
        var gson = new com.google.gson.Gson();
        var legacy = gson.toJsonTree(run).getAsJsonObject();
        var track = legacy.getAsJsonObject("manifest").getAsJsonObject("layout").getAsJsonObject("track");
        track.remove("props");
        track.getAsJsonArray("tiles").forEach(tile -> {
            tile.getAsJsonObject().remove("fromHalf");
            tile.getAsJsonObject().remove("toHalf");
        });
        assertEquals(run, gson.fromJson(legacy, CourseRun.class));
    }

    @Test void practiceAndPrematureExitsCannotEarnAnAward() {
        var journal = new CourseJournal(file());
        journal.prepare(start(false));
        journal.activate();
        journal.confirm(finished);
        assertEquals(ACTIVE, file().read().phase());
        journal.clear();
        assertEquals(CANCELLED, file().read().phase());
        assertThrows(IllegalStateException.class, () -> file().read().settled());
    }

    @Test void practiceFinishSurvivesWithdrawalAndCannotBecomeAPaidRun() {
        var journal = new CourseJournal(file());
        journal.prepare(start(false));
        journal.activate();
        assertThrows(IllegalStateException.class, () -> journal.confirm(new TrialStatus(1, 20, TrialStatus.Hint.ORDER)));
        journal.confirm(finished);
        assertEquals(End.PRACTICED, file().read().end());
        new CourseJournal(file()).clear();
        var old = file().read();
        assertEquals(End.PRACTICED, old.end());
        assertTrue(old.terminal());
        assertThrows(IllegalStateException.class, () -> Parcel.course(old));
        var next = start(true);
        new CourseJournal(file()).prepare(next);
        assertNotEquals(old.id(), file().read().id());
        assertEquals(End.UNKNOWN, file().read().end());
        assertNotEquals(old.id(), Parcel.course(next.activate().confirm(finished).cleared()).id());
    }

    @Test void cancellationsAreNeverMisreportedAsCompletedPractice() {
        for (boolean paid : new boolean[]{true, false}) {
            var run = start(paid).activate();
            assertThrows(IllegalArgumentException.class, () -> run.cleared(End.PRACTICED));
            for (var why : new End[]{End.LEFT, End.BLOCKED, End.CONTROLLER, End.MODE, End.RANGE, End.INTERRUPTED}) {
                var stopped = run.cleared(why);
                assertEquals(why, stopped.cleared().end());
                assertThrows(IllegalStateException.class, () -> Parcel.course(stopped));
                assertThrows(IllegalStateException.class, () -> stopped.confirm(finished));
                var gson = new com.google.gson.Gson();
                var legacy = gson.toJsonTree(stopped).getAsJsonObject();
                legacy.remove("end");
                assertEquals(End.UNKNOWN, gson.fromJson(legacy, CourseRun.class).end());
            }
        }
    }

    @Test void unknownTruncatedOrAlteredRecordsAreNotTreatedAsNewWorlds() throws Exception {
        var path = root.resolve("data/vroomkit/challenge.vk");
        file().put(null, start(true));
        var bytes = Files.readAllBytes(path);
        for (int offset : new int[]{2, 7, bytes.length - 3, -1}) {
            var broken = offset < 0 ? new byte[3] : bytes.clone();
            if (offset >= 0) broken[offset] ^= 1;
            Files.write(path, broken);
            assertThrows(WorldFile.Fault.class, () -> file().put(null, start(true)));
            assertArrayEquals(broken, Files.readAllBytes(path));
        }
    }
}
