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
