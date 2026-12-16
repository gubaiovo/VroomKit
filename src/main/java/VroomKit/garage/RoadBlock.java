package VroomKit.garage;

import VroomKit.VroomKitMod;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Loose track is a thin, recoverable floor tile. Its outline is also its driving surface. */
public class RoadBlock extends HorizontalDirectionalBlock {
    private static final VoxelShape TILE = box(0, 0, 0, 16, 1, 16);

    private static final Map<Direction, VoxelShape> SIGNS = Shapes.rotateHorizontal(
            Shapes.or(box(2, 0, 5, 14, 2, 11), box(2, 2, 7, 14, 15, 9)));
    private final boolean lamp, bridge;

    public static void register(IEventBus bus, DeferredRegister.Items items) {
        var blocks = DeferredRegister.createBlocks(VroomKitMod.MOD_ID);
        for (var name : List.of("launch", "straight", "corner", "star_straight", "star_corner", "star_lamp", "bridge")) {
            items.registerSimpleBlockItem(blocks.registerBlock(name, p -> new RoadBlock(p, name.equals("star_lamp"), name.equals("bridge"))));
        }
        items.registerSimpleBlockItem(blocks.registerBlock("track_slope", TrackSlope::new));
        SceneryBlock.register(blocks, items);
        blocks.register(bus);
    }

    RoadBlock(Properties properties, boolean lamp, boolean bridge) {
        super(properties.noOcclusion().noLootTable().strength(.5f, 4).sound(BlockSoundSets.WOOD)
                .pushReaction(PushReaction.IMMOVEABLE).lightLevel(state -> lamp ? 12 : 0));
        this.lamp = lamp;
        this.bridge = bridge;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return lamp ? SIGNS.get(state.getValue(FACING)) : TILE;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (!context.getLevel().getBlockState(context.getClickedPos()).isAir()) return null;
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        if (bridge) return true;
        var below = pos.below();
        var floor = level.getBlockState(below);
        return !floor.hasBlockEntity() && floor.getFluidState().isEmpty() && floor.isFaceSturdy(level, below, Direction.UP);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                                BlockPos pos, Direction side, BlockPos neighbor, BlockState adjacent,
                                                RandomSource random) {
        if (side == Direction.DOWN && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        return state;
    }

    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of(new ItemStack(this));
    }
}
