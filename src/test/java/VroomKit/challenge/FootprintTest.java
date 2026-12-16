package VroomKit.challenge;

import VroomKit.challenge.Footprint.Edge;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FootprintTest {
    @Test void allApproachesAndTurnsKeepThePlayerOutsideTheNearestEdge() {
        var click = new BlockPos(-109, 77, 346);
        for (var stage : Official.ALL) for (int turns = 0; turns < 4; turns++) {
            var layout = stage.layout(turns);
            for (var area : new Footprint[]{Footprint.of(layout), Footprint.of(layout.track().relativeToStart())}) {
                for (var edge : new Edge[]{Edge.NORTH, Edge.WEST, Edge.SOUTH, Edge.EAST}) {
                    int dx = edge.x * 2, dz = edge.z * 2;
                    assertEquals(edge, area.near(dx, dz));
                    var at = area.origin(click, edge);
                    var offset = click.subtract(at);
                    assertTrue(area.contains(offset.getX(), offset.getZ()));
                    assertFalse(area.contains(offset.getX() + dx, offset.getZ() + dz));
                    assertEquals(click, at.offset(area.offset(edge)));
                }
            }
        }
    }

    @Test void diagonalCornerAndManualAnchorsAlsoWorkWithNegativeOffsets() {
        var area = new Footprint(-9, -5, 2, 2);
        assertEquals(Edge.SOUTH_WEST, area.near(-2, 3));
        assertEquals(new BlockPos(-9, 0, 2), area.offset(Edge.SOUTH_WEST));
        assertEquals(new BlockPos(-3, 0, -5), area.offset(Edge.NORTH));
        var click = new BlockPos(-31, 60, -12);
        assertEquals(click, area.origin(click, Edge.START));
        for (boolean work : new boolean[]{true, false}) {
            var seen = EnumSet.noneOf(Edge.class);
            for (var edge = Edge.NORTH; seen.add(edge); edge = edge.next(work)) {
                assertEquals(click, area.origin(click, edge).offset(area.offset(edge)));
            }
            assertEquals(work ? 9 : 8, seen.size());
            assertEquals(work, seen.contains(Edge.START));
        }
    }
}
