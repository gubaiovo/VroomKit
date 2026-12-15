package VroomKit.room;

import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

import static VroomKit.room.Showcase.Tile.*;

/** A permanent vanilla practice board. The driver brings the car and every box part. */
final class Showcase {
    enum Tile {
        AIR, OAK, BIRCH, SPRUCE, LAMP, BOOKS, SOIL, RISE, MOSS, POPPY, GOLD, TEAL, WHITE, ORANGE, NAVY
    }

    private Showcase() {}

    static Tile tile(int x, int y, int z) {
        if (y == 0) return floor(x, z);

        // North edge: a workroom wall behind the loose-surface climb.
        if (z == 0) {
            if (y == 4) return x % 4 == 2 ? LAMP : SPRUCE;
            if (x % 4 == 0) return SPRUCE;
            return y == 1 ? TEAL : y == 2 && x % 2 != 0 ? BOOKS : BIRCH;
        }
        if (z == 1 && y == 1 && x >= 6 && x <= 13) return x == 6 ? RISE : SOIL;

        // An open straight with matching shoulder marks, including both landing sites.
        if (x == 13 && z >= 3 && z <= 5) {
            if (y == 3) return z == 4 ? LAMP : NAVY;
            if (z != 4 && y < 3) return y == 1 ? TEAL : WHITE;
        }
        if ((z == 8 && x >= 2 && x <= 7) || (z == 10 && x >= 2 && x <= 5)
                || (x == 5 && z == 11) || (x == 7 && z >= 9 && z <= 11)) {
            return y == 1 ? SPRUCE : AIR;
        }

        // South-facing display space. Leave the center of the counter free for the real case.
        if (z == 7 && x >= 10 && x <= 14) {
            if (y == 1) return SPRUCE;
            if (y == 4) return x == 12 ? LAMP : BIRCH;
            return x == 10 || x == 14 ? BOOKS : TEAL;
        }
        if (z == 8 && x >= 11 && x <= 13 && y == 1) return x == 12 ? WHITE : BOOKS;
        if (z == 8 && (x == 10 || x == 14) || z == 2 && (x == 11 || x == 14)) {
            return y == 1 ? MOSS : y == 2 ? POPPY : AIR;
        }
        return AIR;
    }

    private static Tile floor(int x, int z) {
        if (z == 1 && x >= 3 && x <= 6) return SOIL;
        if (z >= 3 && z <= 5 && x >= 1 && x <= 14) {
            return switch (x) {
                case 2, 11 -> z == 4 ? NAVY : WHITE;
                case 3 -> GOLD;
                case 6 -> TEAL;
                case 8 -> WHITE;
                case 9 -> ORANGE;
                default -> z == 4 ? BIRCH : NAVY;
            };
        }
        if (x == 0 || x == 16 || z == 0 || z == 12) return x == 6 && z == 12 ? GOLD : SPRUCE;
        if (z == 2 || z == 6) return x % 4 == 0 ? LAMP : BIRCH;
        if (x == 2 && (z == 9 || z == 1)) return GOLD;
        return OAK;
    }

    static BlockState state(RoomPlan.Cell cell) {
        var tile = tile(cell.x(), cell.y(), cell.z());
        Block block = switch (tile) {
            case AIR -> Blocks.AIR;
            case OAK -> Blocks.OAK_PLANKS;
            case BIRCH -> Blocks.BIRCH_PLANKS;
            case SPRUCE -> Blocks.SPRUCE_PLANKS;
            case LAMP -> Blocks.SEA_LANTERN;
            case BOOKS -> Blocks.BOOKSHELF;
            case SOIL -> Blocks.COARSE_DIRT;
            case RISE -> Blocks.SANDSTONE_STAIRS;
            case MOSS -> Blocks.MOSS_BLOCK;
            case POPPY -> Blocks.POPPY;
            case GOLD -> Blocks.CONCRETE.pick(DyeColor.YELLOW);
            case TEAL -> Blocks.CONCRETE.pick(DyeColor.CYAN);
            case WHITE -> Blocks.CONCRETE.pick(DyeColor.WHITE);
            case ORANGE -> Blocks.CONCRETE.pick(DyeColor.ORANGE);
            case NAVY -> Blocks.CONCRETE.pick(DyeColor.BLUE);
        };
        var state = block.defaultBlockState();
        return tile == RISE ? state.setValue(StairBlock.FACING, Direction.EAST) : state;
    }
}
