package VroomKit.challenge;

import VroomKit.challenge.LocalWork.Road;
import VroomKit.challenge.Track.Prop;
import VroomKit.challenge.Track.Tile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static VroomKit.challenge.Track.Part.*;
import static org.junit.jupiter.api.Assertions.*;

class SceneWorkTest {
    @Test void allThreeExamplesKeepEveryLayerButNeverContainAnAward() {
        for (var stage : Official.ALL) {
            var work = LocalWork.example(stage);
            var road = (Road) work.design();
            assertEquals(stage.manifest().count(), road.bill().values().stream().mapToInt(i -> i).sum());
            assertEquals(stage.layout(0).tiles().size(), road.roadOnly().bill().values().stream().mapToInt(i -> i).sum());
            assertEquals(work, LocalWork.read(work.json()));
            assertEquals(road, road.clockwise().clockwise().clockwise().clockwise());
            assertEquals(road.track(), RoutePreview.read(work.json()).track());
            assertEquals("VroomKit", work.credit());
            for (String key : List.of("car", "reward", "official", "stage", "script", "owner", "inventory")) {
                assertFalse(work.json().contains("\"" + key + "\""));
                var fake = "{\"" + key + "\":true," + work.json().substring(1);
                assertThrows(WorkCodec.Invalid.class, () -> WorkCodec.preview(fake));
            }
            assertThrows(IllegalArgumentException.class, () -> Official.validate(stage.key(), RouteJson.parse(work.json())));
        }
        assertEquals("flat_route", LocalWork.example(Official.C01).design().kind());
        assertEquals("scene_route", LocalWork.example(Official.find("vroomkit:c02", 1)).design().kind());
    }

    @Test void externalDecorIsOnlyAChoiceWithAnExplicitLocalSubstitute(@TempDir Path folder) throws Exception {
        var source = LocalWork.example(Official.find("vroomkit:c03", 1));
        String plain = source.json();
        String json = plain.replace("\"vroomkit:planter\"", "\"flowers:box\",\"vroomkit:planter\"");
        var file = Files.writeString(folder.resolve("garden.json"), json);
        assertThrows(WorkCodec.Invalid.class, () -> LocalWork.read(json));
        var offer = WorkFiles.preview(file);
        assertEquals(Map.of("flowers:box", PLANTER), offer.replacements());
        assertEquals(source, offer.work());
        assertEquals(offer, WorkCodec.preview(offer.document()));
        assertEquals(json, Files.readString(file));
        for (String bad : List.of(
                json.replace("flowers:box", "../anywhere"),
                json.replace("flowers:box", "vroomkit:unknown"),
                json.replace("vroomkit:planter", "vroomkit:bridge"),
                json.replace("vroomkit:planter", "vroomkit:series_key"),
                json.replace("vroomkit:scene_route_v1", "garden:route"),
                plain.replace("vroomkit:straight", "flowers:bridge"),
                plain.replace("vroomkit:wall", "vroomkit:unknown"),
                plain.replace("vroomkit:roof", "vroomkit:lamp"),
                plain.replace("\"schema\":1", "\"schema\":2"),
                plain.replace("vroomkit:planter", "flowers:box"))) {
            assertThrows(WorkCodec.Invalid.class, () -> WorkCodec.preview(bad));
        }
    }

    @Test void maximumLengthAndDecorStillFitOneRequest() {
        var cells = new ArrayList<Tile>();
        for (int row = 0; row < 4; row++) {
            for (int i = 0; i < 64; i++) cells.add(new Tile(row % 2 == 0 ? i : 63 - i, -row, STRAIGHT));
        }
        var props = new ArrayList<Prop>();
        for (int x = -64; x < 0; x++) for (int z = 10; z < 13; z++) props.add(new Prop(x, 0, z, PLANTER));
        var track = new Track(Track.connect(cells).tiles(), props);
        var work = LocalWork.example(Official.C01).fork("街".repeat(48), "楼".repeat(40), new Road(track));
        var document = WorkCodec.preview(work.json()).document();
        assertTrue(document.getBytes(StandardCharsets.UTF_8).length <= Studio.DOCUMENT);
        assertEquals(work, LocalWork.read(document));
        assertEquals(448, work.design().bill().values().stream().mapToInt(i -> i).sum());
    }

    @Test void changingAnOldBendDoesNotFlattenTheBridgeOrDeleteItsGarden() {
        var original = (Road) LocalWork.example(Official.find("vroomkit:c02", 1)).design();
        var edit = original.turn(13);
        assertEquals(original.track().props(), edit.track().props());
        assertEquals(original.bill(), edit.bill());
        assertEquals(original, edit.turn(13));
        String flat = LocalWork.example(Official.C01).json();
        for (var piece : List.of("bridge", "track_slope", "wall", "launch")) {
            assertThrows(WorkCodec.Invalid.class, () -> LocalWork.read(flat.replace("vroomkit:straight", "vroomkit:" + piece)));
        }
    }
}
