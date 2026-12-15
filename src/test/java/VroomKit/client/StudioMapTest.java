package VroomKit.client;

import VroomKit.challenge.RouteDraft;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StudioMapTest {
    @Test void fitPanAndZoomKeepAPointUnderThePointer() {
        var route = RouteDraft.start(false).click(-4, 0, false).click(-4, 6, false);
        for (int width : new int[]{140, 225}) {
            var map = StudioMap.fit(route, 14, 40, width, 118);
            for (var point : route.path()) {
                int x = map.x(point.x()), y = map.y(point.z());
                assertTrue(map.inside(x, y));
                var moved = map.pan(-12, 15).zoom(x - 12, y + 15, 2);
                assertEquals(point.x(), moved.column(x - 12));
                assertEquals(point.z(), moved.row(y + 15));
            }
        }
    }
}
