package VroomKit.room;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static VroomKit.room.RoomPlan.*;
import static VroomKit.room.RoomPlan.Piece.*;
import static org.junit.jupiter.api.Assertions.*;

class RoomPlanTest {
    @Test
    void eachCellIsVisitedOnceFromBottomToTop() {
        assertEquals(17 * 13 * 5, CELLS.size());
        var positions = new HashSet<List<Integer>>();
        int previousY = 0;
        int solids = 0;
        for (var c : CELLS) {
            assertTrue(c.x() >= 0 && c.x() < WIDTH);
            assertTrue(c.z() >= 0 && c.z() < DEPTH);
            assertTrue(c.y() >= previousY && c.y() < HEIGHT);
            previousY = c.y();
            assertTrue(positions.add(List.of(c.x(), c.y(), c.z())));
            if (c.y() == 0) assertNotEquals(AIR, c.piece());
            if (c.piece() != AIR) solids++;
        }
        assertEquals(403, solids);
    }

    @Test
    void blueprintCanRebuildEveryLayerIncludingClearance() throws IOException {
        try (var in = getClass().getResourceAsStream("/garden-room.txt")) {
            assertNotNull(in);
            var rows = new String(in.readAllBytes(), StandardCharsets.US_ASCII)
                    .lines().filter(line -> !line.isEmpty()).toList();
            assertEquals(HEIGHT * DEPTH, rows.size());
            rows.forEach(row -> assertEquals(WIDTH, row.length()));
            String symbols = ".ob#cySGLt=-h>M*+";
            var pieces = List.of(AIR, OAK, BIRCH, SPRUCE, CYAN, YELLOW, IVORY, GLASS, LIGHT,
                    LEG, TABLE, CARPET, STEP, STAIRS_EAST, MOSS, POPPY, DANDELION);
            assertEquals(Piece.values().length, pieces.size());
            for (var c : CELLS) {
                char expected = rows.get(c.y() * DEPTH + c.z()).charAt(c.x());
                assertEquals(expected, symbols.charAt(pieces.indexOf(c.piece())), c::toString);
            }
        }
    }

    @Test
    void approachAndLandingFitTheStaticSample() {
        assertTrue(Math.hypot(BODY_LENGTH, BODY_WIDTH) < 1);
        assertEquals(0.35, (1 - BODY_WIDTH) / 2, 1.0e-6);
        assertEquals(CARPET, piece(8, 1, 6));
        assertEquals(AIR, piece(8, 2, 6));
        assertEquals(LIGHT, piece(8, 3, 6));
        assertTrue(2 - 1.0 / 16 > BODY_HEIGHT);
        for (int x = 2; x <= 10; x++) {
            if (x != 8) assertEquals(AIR, piece(x, 1, 6));
            assertEquals(AIR, piece(x, 2, 6));
        }
        for (int x = 12; x < 16; x++) {
            for (int z = 5; z <= 7; z++) {
                assertNotEquals(AIR, piece(x, 1, z));
                assertEquals(AIR, piece(x, 2, z));
            }
        }
    }

    private static Piece piece(int x, int y, int z) {
        return CELLS.stream().filter(c -> c.x() == x && c.y() == y && c.z() == z)
                .findFirst().orElseThrow().piece();
    }
}
