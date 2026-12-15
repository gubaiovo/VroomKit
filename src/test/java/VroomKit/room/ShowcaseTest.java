package VroomKit.room;

import org.junit.jupiter.api.Test;

import static VroomKit.room.Showcase.Tile.*;
import static VroomKit.room.Showcase.tile;
import static org.junit.jupiter.api.Assertions.*;

class ShowcaseTest {
    @Test
    void theTwoStopsShareAStartAndALidOnAClearStraight() {
        for (int z = 3; z <= 5; z++) {
            assertEquals(GOLD, tile(3, 0, z));
            assertEquals(TEAL, tile(6, 0, z));
            assertEquals(WHITE, tile(8, 0, z));
            assertEquals(ORANGE, tile(9, 0, z));
            for (int x = 1; x <= 12; x++) {
                for (int y = 1; y < RoomPlan.HEIGHT; y++) assertEquals(AIR, tile(x, y, z));
            }
        }
    }

    @Test
    void theTwoTireLanesAndTheDisplayAreSeparate() {
        for (int x = 3; x <= 6; x++) {
            assertEquals(SOIL, tile(x, 0, 1));
            assertEquals(x == 6 ? RISE : AIR, tile(x, 1, 1));
            assertEquals(OAK, tile(x, 0, 9));
            assertEquals(AIR, tile(x, 1, 9));
            assertEquals(SPRUCE, tile(x, 1, 8));
            assertEquals(x == 6 ? AIR : SPRUCE, tile(x, 1, 10));
        }
        for (int x = 7; x <= 12; x++) assertEquals(SOIL, tile(x, 1, 1));
        // An unobstructed side aisle lets the driver walk between all starts.
        for (int z = 1; z <= 10; z++) {
            assertEquals(AIR, tile(1, 1, z));
            assertEquals(AIR, tile(1, 2, z));
        }
        assertEquals(SPRUCE, tile(7, 1, 9));
        assertEquals(AIR, tile(6, 1, 11));
        assertEquals(WHITE, tile(12, 1, 8));
        assertEquals(AIR, tile(12, 2, 8));
        for (var c : RoomPlan.CELLS) {
            if (c.y() == 0) assertNotEquals(AIR, tile(c.x(), c.y(), c.z()));
            if (tile(c.x(), c.y(), c.z()) == POPPY) assertEquals(MOSS, tile(c.x(), c.y() - 1, c.z()));
        }
    }
}
