package VroomKit.challenge;

import VroomKit.challenge.LocalWork.Pin;
import VroomKit.challenge.LocalWork.Pins;
import VroomKit.challenge.LocalWork.Road;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RouteDraftTest {
    @Test void aBendCanBeFlippedWithoutBuyingAnyExtraTrack() {
        var line = RouteDraft.start(false).click(4, 0, false).click(4, -2, false).click(2, -2, false);
        assertTrue(line.corner(4));
        assertTrue(line.corner(6));
        assertEquals(Map.of("launch", 1, "straight", 5, "corner", 2, "light_tray", 1), line.design().bill());
        var flipped = line.click(4, -2, false);
        assertEquals(new Pin(6, 0, -2), flipped.path().getLast());
        assertEquals(new Pin(2, 0, -2), line.path().getLast());
        assertEquals(line.design().bill(), flipped.design().bill());
        assertEquals(line, flipped.click(4, -2, false));
        assertEquals(flipped, flipped.rotate().rotate().rotate().rotate());
        assertEquals(((Road) flipped.design()).clockwise(), flipped.rotate().design());
    }

    @Test void truncationRefitsTheEndpointAndBadMovesLeaveThePreviousDraftAlone() {
        var start = RouteDraft.start(false);
        assertThrows(IllegalArgumentException.class, start::design);
        assertThrows(IllegalArgumentException.class, () -> start.click(2, 2, false));
        var line = start.click(-5, 0, false).click(-5, 5, false).click(-2, 5, false);
        assertThrows(IllegalArgumentException.class, () -> line.click(-2, -1, false));
        assertThrows(IllegalArgumentException.class, () -> line.click(65, 5, false));
        assertEquals(14, line.path().size());
        var shortLine = line.click(-5, 0, true);
        assertEquals(start.click(-4, 0, false), shortLine);
        assertEquals(start, shortLine.click(-1, 0, true));
    }

    @Test void bridgeAndGrassCanShareACellButCannotBeFlattenedOverOneAnother() {
        var line = RouteDraft.start(false).click(9, 0, false);
        var arch = line.bridge(6, 4);
        var garden = arch.decorate(5, 0, Track.Part.MEADOW, false);
        assertEquals(4, garden.design().bill().get("track_slope"));
        assertEquals(3, garden.design().bill().get("bridge"));
        assertEquals(1, garden.design().bill().get("meadow"));
        assertEquals(garden, garden.rotate().rotate().rotate().rotate());
        assertThrows(IllegalArgumentException.class, () -> garden.flatten(5));
        assertThrows(IllegalArgumentException.class, () -> garden.click(5, 0, true));
        assertThrows(IllegalArgumentException.class, () -> garden.bridge(2, 3));
        assertEquals(line, garden.decorate(5, 0, Track.Part.MEADOW, true).flatten(2));
        assertEquals(line, arch.flatten(7));
        var corner = garden.click(9, 4, false);
        assertTrue(corner.corner(9));
        assertEquals(garden, corner.click(9, 1, true));
        assertEquals(1, line.bridge(3, 3).design().bill().get("bridge"));
    }

    @Test void aDoorwayCanBeBuiltFromTheSideAndRemovedOnePanelAtATime() {
        var path = RouteDraft.start(false).click(6, 0, false);
        var wall = path.decorate(3, -1, Track.Part.WALL, false);
        var tower = wall.decorate(3, -1, Track.Part.ROOF, false);
        var gate = tower.decorate(3, 0, Track.Part.ROOF, false);
        assertEquals(2, gate.top(3, 0).y());
        assertThrows(IllegalArgumentException.class, () -> gate.decorate(3, -1, Track.Part.LAMP, true));
        assertEquals(tower, gate.decorate(3, 0, Track.Part.LAMP, true));
        assertEquals(path, tower.decorate(3, -1, Track.Part.ROOF, true).decorate(3, -1, Track.Part.WALL, true));
        assertThrows(IllegalArgumentException.class, () -> path.decorate(3, 0, Track.Part.PLANTER, false));
        assertThrows(IllegalArgumentException.class, () -> wall.click(1, 0, true));
    }

    @Test void editingBundledScenesRetainsPropHeightsAndTurns() {
        for (var stage : Official.ALL) {
            var model = LocalWork.example(stage);
            var draft = RouteDraft.of(model.design());
            assertEquals(model.design(), draft.design());
            assertEquals(draft, draft.rotate().rotate().rotate().rotate());
            assertEquals(stage.layout(0).track().props().size(), draft.props().size());
        }
    }

    @Test void markersCanBeRaisedAndRemovedIndividuallyWithoutMovingTheOrigin() {
        var marks = RouteDraft.start(true).click(3, 2, false).click(-90, 70, false).elevation(2, -1);
        assertEquals(marks, marks.elevation(0, 1));
        var finalPath = marks.click(3, 2, true);
        assertEquals(2, finalPath.path().size());
        assertEquals(new Pin(-90, -1, 70), finalPath.path().getLast());
        assertEquals(Map.of(), finalPath.design().bill());
        var goal = new RouteDraft(finalPath.path(), true, true).rotate();
        assertTrue(((Pins) goal.design()).stop());
        assertEquals(new Pin(-70, -1, -90), goal.path().getLast());
    }
}
