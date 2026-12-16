package VroomKit.client;

import VroomKit.challenge.RouteDraft;
import VroomKit.challenge.Track.Part;
import org.junit.jupiter.api.Test;

import static VroomKit.client.RouteTools.Tool.*;
import static org.junit.jupiter.api.Assertions.*;

class RouteToolsTest {
    @Test void onlyASecondValidPointCommitsTheBridge() {
        var line = RouteDraft.start(false).click(12, 0, false);
        var tools = new RouteTools();
        tools.select(BRIDGE);
        assertNull(tools.preview(line, 0, 0));
        assertSame(line, tools.click(line, 7, 0, false));
        assertNull(tools.preview(line, 11, 0));
        assertEquals(7, tools.start());
        assertSame(line, tools.click(line, 11, 0, true));
        assertEquals(-1, tools.start());
        tools.click(line, 7, 0, false);
        var bridge = tools.click(line, 4, 0, false);
        assertEquals(4, bridge.design().bill().get("bridge"));
        assertSame(line, tools.history(bridge, false));
        assertSame(bridge, tools.history(line, true));
        assertEquals(line, tools.click(bridge, 5, 0, true));
    }

    @Test void previewTracksTheCurrentToolAndRightClickKeepsTheRoad() {
        var line = RouteDraft.start(false).click(9, 0, false);
        var tools = new RouteTools();
        assertNull(tools.preview(line, 3, -1));
        tools.select(SCENERY);
        assertEquals(Part.MEADOW, tools.preview(line, 3, -1).top(3, -1).part());
        tools.material(Part.WALL);
        var wall = tools.click(line, 3, -1, false);
        assertEquals(Part.WALL, wall.top(3, -1).part());
        assertNull(tools.preview(line, 3, 0));
        assertEquals(line, tools.click(wall, 3, -1, true));
        tools.select(ROAD);
        assertEquals(RouteDraft.start(false), tools.click(line, 1, 0, true));
    }
}
