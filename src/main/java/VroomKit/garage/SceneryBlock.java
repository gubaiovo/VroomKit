package VroomKit.garage;

import VroomKit.challenge.Track.Part;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Loose scenery can be placed again outside a course. A two-cell piece has one recoverable base. */
final class SceneryBlock extends Block {
    private final VoxelShape shape;

    static void register(DeferredRegister.Blocks blocks, DeferredRegister.Items items) {
        for (var part : Part.values()) {
            if (!part.scenery()) continue;
            items.registerSimpleBlockItem(blocks.registerBlock(part.item, p -> part.height == 2
                    ? new Tall(p, part) : new SceneryBlock(p, part)));
        }
    }

    private static Properties material(Properties properties) {
        return properties.noOcclusion().noLootTable().strength(.5f, 4)
                .sound(BlockSoundSets.WOOD).pushReaction(PushReaction.IMMOVEABLE);
    }

    private SceneryBlock(Properties properties, Part part) {
        super(material(properties));
        shape = switch (part) {
            case MEADOW -> box(0, 0, 0, 16, 4, 16);
            case PLANTER -> box(1, 0, 1, 15, 16, 15);
            default -> Shapes.block();
        };
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return context.getLevel().getBlockState(context.getClickedPos()).isAir() ? defaultBlockState() : null;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of(new ItemStack(this));
    }

    /** Use the game's paired placement and removal paths, including creative removal of the upper half. */
    private static final class Tall extends DoublePlantBlock {
        private static final VoxelShape POST = box(5, 0, 5, 11, 16, 11);
        private final boolean lamp;

        Tall(Properties properties, Part part) {
            super(material(properties).lightLevel(s -> part == Part.LAMP && s.getValue(HALF) == DoubleBlockHalf.UPPER ? 13 : 0));
            lamp = part == Part.LAMP;
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return lamp ? POST : Shapes.block();
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            var pos = context.getClickedPos();
            var level = context.getLevel();
            var player = context.getPlayer();
            if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()
                    || player == null || !level.getWorldBorder().isWithinBounds(pos.above())) return null;
            if (level instanceof ServerLevel server && !player.mayInteract(server, pos.above())) return null;
            var upper = defaultBlockState().setValue(HALF, DoubleBlockHalf.UPPER);
            if (!level.isUnobstructed(upper, pos.above(), CollisionContext.of(player))) return null;
            return super.getStateForPlacement(context);
        }

        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
            if (state.getValue(HALF) == DoubleBlockHalf.UPPER) return super.canSurvive(state, level, pos);
            var floor = level.getBlockState(pos.below());
            return !floor.hasBlockEntity() && floor.isFaceSturdy(level, pos.below(), Direction.UP);
        }

        @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return state.getValue(HALF) == DoubleBlockHalf.LOWER ? List.of(new ItemStack(this)) : List.of();
        }
    }
}
