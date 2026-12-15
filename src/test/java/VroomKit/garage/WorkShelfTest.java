package VroomKit.garage;

import VroomKit.challenge.LocalWork;
import VroomKit.challenge.LocalWork.*;
import VroomKit.challenge.SeriesCars;
import VroomKit.challenge.Track;
import VroomKit.challenge.Track.Tile;
import VroomKit.challenge.WorkCodec;
import VroomKit.challenge.WorkFiles;
import VroomKit.motion.Tires;
import VroomKit.workshop.Shell;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static VroomKit.challenge.Track.Part.*;
import static org.junit.jupiter.api.Assertions.*;

class WorkShelfTest {
    @TempDir Path root;
    private final UUID owner = UUID.randomUUID();
    private final Road road = new Road(new Track(List.of(
            new Tile(0, 0, LAUNCH), new Tile(1, 0, STRAIGHT), new Tile(2, 0, STRAIGHT),
            new Tile(3, 0, STRAIGHT), new Tile(4, 0, CORNER), new Tile(4, -1, STRAIGHT),
            new Tile(4, -2, CORNER), new Tile(3, -2, STRAIGHT), new Tile(2, -2, TRAY))));
    private final LocalWork work = new LocalWork(Key.fresh(), "Loop", "Wind", null, road);

    @Test void turningTheSecondBendRetainsTheBillAndParent() {
        var east = road.turn(6);
        assertEquals(new Tile(6, -2, TRAY), east.track().tiles().getLast());
        assertEquals(road, east.turn(6));
        assertEquals(Map.of("straight", 5, "corner", 2, "light_tray", 1, "launch", 1), east.bill());
        assertEquals(road.bill(), east.bill());
        assertEquals(road, road.clockwise().clockwise().clockwise().clockwise());
        var child = work.fork("Outside", "Reader", east);
        assertNotEquals(child.key(), work.key());
        assertEquals(work.key(), child.parent().key());
        assertEquals("Wind", child.parent().credit());
        assertEquals(child, LocalWork.read(child.json()));
    }

    @Test void importingTwiceNeverConfersRevisionRights() {
        var shelf = WorkShelf.empty(owner).accept(work);
        assertSame(shelf, shelf.accept(LocalWork.read(work.json())));
        assertFalse(shelf.canRevise(work));
        var changed = new LocalWork(work.key(), "Other", "", null, road.turn(6));
        assertThrows(IllegalArgumentException.class, () -> shelf.accept(changed));
        var next = work.revise("Day two", "", road.turn(6));
        assertThrows(IllegalArgumentException.class, () -> shelf.revise(work, next));
        assertEquals(2, shelf.accept(next).entries().size());
        var local = WorkShelf.empty(owner).create(work).revise(work, next);
        assertTrue(local.canRevise(next));
        assertFalse(local.canRevise(work));
        assertEquals(work, local.find(work.key()).work());
        var copy = next.fork("Fork", "", road);
        assertEquals(WorkShelf.Source.UNVERIFIED, shelf.source(copy));
        assertEquals(WorkShelf.Source.LINKED, local.source(copy));
        var log = new WorldFile<>(root.resolve("works.vk"), WorkShelf.class);
        log.put(null, local);
        assertEquals(local, log.read());
    }

    @Test void atomicLocalExportIsOptInAndNeverOverwritesInput() throws IOException {
        var io = new WorkFiles(root);
        assertEquals(List.of(), io.names());
        assertFalse(Files.exists(root.resolve("vroomkit")));
        var name = io.export(work);
        assertEquals(name, io.export(work));
        assertEquals(work, io.read(name));
        var path = root.resolve(WorkFiles.FOLDER).resolve(name);
        Files.copy(path, path.resolveSibling("another.json"));
        assertEquals(io.read("another.json"), io.read(name));
        var other = new LocalWork(work.key(), "Other", "", null, road);
        assertThrows(IOException.class, () -> io.export(other));
        assertEquals(work, io.read(name));
        assertThrows(IOException.class, () -> io.read("../../other.json"));
        assertThrows(IOException.class, () -> io.read(path.toString()));
        Files.write(path, new byte[LocalWork.MAX_BYTES + 1]);
        assertThrows(IOException.class, () -> io.read(name));
        Files.write(path, new byte[]{(byte) 0xc3, 0x28});
        assertThrows(IOException.class, () -> io.read(name));
    }

    @Test void shellsAndMarkersContainOnlyConstructionData() {
        var body = new Body(SeriesCars.PAPER_MOON.body(), "ivory", Tires.TREAD);
        assertEquals(1, body.bill().get("planks"));
        assertEquals(1, body.bill().get("tire_tread"));
        assertEquals(-1, body.bill().get("tire_road"));
        assertEquals(Map.of("iron_ingot", 1, "planks", 1, "redstone", 1), new Body(Shell.STOCK, "mint", Tires.ROAD).bill());
        var pins = new Pins(List.of(new Pin(0, 0, 0), new Pin(3, 2, 15), new Pin(1, 0, 1)), true);
        assertTrue(pins.bill().isEmpty());
        for (var draft : List.of(work.fork("Shell", "", body), work.fork("Course", "", pins))) {
            var json = draft.json();
            assertEquals(draft, LocalWork.read(json));
            for (var field : List.of("car_id", "owner", "inventory", "reward", "official", "world", "note")) {
                assertFalse(json.contains("\"" + field + "\""));
                assertThrows(WorkCodec.Invalid.class, () -> LocalWork.read("{\"" + field + "\":true," + json.substring(1)));
            }
        }
        assertThrows(IllegalArgumentException.class, () -> new Pins(List.of(new Pin(0, 0, 0), new Pin(0, 0, 0)), false));
    }

    @Test void errorsDistinguishVersionDependenciesAndUnknownFields() {
        var json = work.json();
        assertEquals(WorkCodec.Issue.VERSION, rejected(json.replace("\"schema\":1", "\"schema\":2")));
        assertEquals(WorkCodec.Issue.DEPENDENCY, rejected(json.replace("flat_route_v1", "other")));
        assertEquals(WorkCodec.Issue.PART, rejected(json.replace("vroomkit:corner", "vroomkit:unknown")));
        assertEquals(WorkCodec.Issue.BOUNDS, rejected(json.replace("[1,0,0]", "[500,0,0]")));
        assertEquals(WorkCodec.Issue.PATH, rejected(json.replace("[1,0,0]", "[0,0,0]")));
        assertEquals(WorkCodec.Issue.FIELD, rejected("{\"script\":1," + json.substring(1)));
        assertEquals(WorkCodec.Issue.FORMAT, rejected("{\"schema\":1," + json.substring(1)));
        assertEquals(WorkCodec.Issue.IDENTITY, rejected(json.replace("Wind", "§4red")));
    }

    private static WorkCodec.Issue rejected(String json) {
        return assertThrows(WorkCodec.Invalid.class, () -> LocalWork.read(json)).issue;
    }
}
