package VroomKit.room;

import VroomKit.motion.ShortChassis;
import java.util.ArrayList;
import java.util.List;

import static VroomKit.room.RoomPlan.Piece.*;

/** Local coordinates start at the northwest floor block, with +X east and +Z south. */
final class RoomPlan {
    static final int WIDTH = 17;
    static final int HEIGHT = 5;
    static final int DEPTH = 13;
    static final double BODY_LENGTH = ShortChassis.LENGTH;
    static final double BODY_WIDTH = ShortChassis.WIDTH;
    static final double BODY_HEIGHT = ShortChassis.HEIGHT;

    enum Piece {
        AIR, OAK, BIRCH, SPRUCE, CYAN, YELLOW, IVORY, GLASS, LIGHT,
        LEG, TABLE, CARPET, STEP, STAIRS_EAST, MOSS, POPPY, DANDELION
    }

    record Cell(int x, int y, int z, Piece piece) {}

    static final List<Cell> CELLS = create();

    // Build from the ground up, including empty space in the clearance check.
    private static List<Cell> create() {
        var cells = new ArrayList<Cell>(WIDTH * HEIGHT * DEPTH);
        for (int y = 0; y < HEIGHT; y++) {
            for (int z = 0; z < DEPTH; z++) {
                for (int x = 0; x < WIDTH; x++) {
                    cells.add(new Cell(x, y, z, pieceAt(x, y, z)));
                }
            }
        }
        return List.copyOf(cells);
    }

    private static Piece pieceAt(int x, int y, int z) {
        if (y == 0) return floor(x, z);
        if (x == 0 || z == 0) return wall(x + z, y);

        // Four table legs, two blocks of headroom and a lower-slab top.
        if (x >= 3 && x <= 6 && z >= 4 && z <= 8) {
            if (y == 3) return TABLE;
            if (y < 3 && (x == 3 || x == 6) && (z == 4 || z == 8)) return LEG;
        }

        if (x == 8 && z >= 5 && z <= 7) {
            if (y == 3) return z == 6 ? LIGHT : YELLOW;
            if (y < 3 && z != 6) return CYAN;
            if (y == 1) return CARPET;
        }

        // Two parallel approaches to the same raised landing.
        if (x == 11 && y == 1 && z == 6) return STEP;
        if (x == 11 && y == 1 && z == 5) return STAIRS_EAST;
        if (x >= 12 && x <= 15 && z >= 4 && z <= 8) {
            if (z == 4 || z == 8) {
                if (y == 1) return MOSS;
                if (y == 2) return (x + z / 4) % 2 == 0 ? POPPY : DANDELION;
            }
            if (y == 1) return x == 14 && z == 6 ? YELLOW : BIRCH;
        }
        return AIR;
    }

    private static Piece floor(int x, int z) {
        if (x == 0 || z == 0 || x == WIDTH - 1 || z == DEPTH - 1) return SPRUCE;
        if (x == 2 && z == 10) return YELLOW;
        if (x == 2 && z == 6) return CYAN;
        if ((x == 2 && z > 6 && z < 10) || (z == 6 && x > 2 && x < 12)) return BIRCH;
        return OAK;
    }

    private static Piece wall(int along, int y) {
        if (y == 1) return CYAN;
        if (y == 4) return along % 4 == 0 ? LIGHT : SPRUCE;
        return along % 4 < 2 ? IVORY : GLASS;
    }
}
