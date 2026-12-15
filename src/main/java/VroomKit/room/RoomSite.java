package VroomKit.room;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.ArrayList;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static VroomKit.room.RoomPlan.*;

record RoomSite(ServerLevel level, BlockPos origin) {
    private BlockPos end() {
        return origin.offset(WIDTH - 1, HEIGHT - 1, DEPTH - 1);
    }

    void requireLoaded(ServerPlayer player, boolean sample) throws CommandSyntaxException {
        var last = sample ? origin.above() : end();
        if (level != player.level() || !level.isInWorldBounds(origin) || !level.isInWorldBounds(last)
                || !level.mayInteract(player, origin) || !level.mayInteract(player, last)
                || player.distanceToSqr(Vec3.atCenterOf(origin)) > 32 * 32) {
            throw error("bounds");
        }
        // Collision lookups can include the adjoining block. Never request a new chunk.
        for (int x = section(origin.getX() - 1); x <= section(last.getX() + 1); x++) {
            for (int z = section(origin.getZ() - 1); z <= section(last.getZ() + 1); z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) throw error("unloaded");
            }
        }
    }

    private static int section(int coordinate) {
        return SectionPos.blockToSectionCoord(coordinate);
    }

    void build(ServerPlayer player) throws CommandSyntaxException {
        build(player, cell -> state(cell.piece()));
    }

    void build(ServerPlayer player, Function<Cell, BlockState> layout) throws CommandSyntaxException {
        var bounds = new AABB(Vec3.atLowerCornerOf(origin), Vec3.atLowerCornerOf(end()).add(1, 1, 1));
        if (!level.getEntities((Entity) null, bounds, Entity::isAlive).isEmpty()) throw error("occupied");
        for (var cell : CELLS) {
            var pos = position(cell);
            if (!level.mayInteract(player, pos) || !clear(pos)) throw error("blocked", pos.toShortString());
        }

        // Same server tick. Recheck each write in case a neighbor update filled the space.
        var placed = new ArrayList<Cell>();
        for (var cell : CELLS) {
            var block = layout.apply(cell);
            if (block.isAir()) continue;
            var pos = position(cell);
            if (!clear(pos) || !level.setBlock(pos, block, Block.UPDATE_ALL)) {
                for (var previous : placed.reversed()) {
                    var target = position(previous);
                    if (level.getBlockState(target) == layout.apply(previous)) {
                        level.setBlock(target, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
                throw error("interrupted", pos.toShortString());
            }
            placed.add(cell);
        }
    }

    private boolean clear(BlockPos pos) {
        return level.getBlockState(pos) == Blocks.AIR.defaultBlockState() && level.getBlockEntity(pos) == null;
    }

    void checkLayout() throws CommandSyntaxException {
        for (var cell : CELLS) {
            var pos = position(cell);
            var actual = level.getBlockState(pos);
            var expected = state(cell.piece());
            if (actual != expected && !(cell.piece() == Piece.AIR && actual.isAir())) {
                throw error("mismatch", pos.toShortString(), expected.getBlock().getName(), actual.getBlock().getName());
            }
        }
    }

    private BlockPos position(Cell cell) {
        return origin.offset(cell.x(), cell.y(), cell.z());
    }

    private static BlockState state(Piece piece) {
        Block block = switch (piece) {
            case AIR -> Blocks.AIR;
            case OAK -> Blocks.OAK_PLANKS;
            case BIRCH -> Blocks.BIRCH_PLANKS;
            case SPRUCE -> Blocks.SPRUCE_PLANKS;
            case CYAN -> Blocks.CONCRETE.pick(DyeColor.CYAN);
            case YELLOW -> Blocks.CONCRETE.pick(DyeColor.YELLOW);
            case IVORY -> Blocks.SMOOTH_SANDSTONE;
            case GLASS -> Blocks.GLASS;
            case LIGHT -> Blocks.SEA_LANTERN;
            case LEG -> Blocks.STRIPPED_SPRUCE_WOOD;
            case TABLE -> Blocks.SPRUCE_SLAB;
            case CARPET -> Blocks.CARPET.pick(DyeColor.CYAN);
            case STEP -> Blocks.OAK_SLAB;
            case STAIRS_EAST -> Blocks.SPRUCE_STAIRS;
            case MOSS -> Blocks.MOSS_BLOCK;
            case POPPY -> Blocks.POPPY;
            case DANDELION -> Blocks.DANDELION;
        };
        var state = block.defaultBlockState();
        return piece == Piece.STAIRS_EAST ? state.setValue(StairBlock.FACING, Direction.EAST) : state;
    }

    static CommandSyntaxException error(String key, Object... args) {
        return new SimpleCommandExceptionType(Component.translatable("vroomkit.room." + key, args)).create();
    }
}
