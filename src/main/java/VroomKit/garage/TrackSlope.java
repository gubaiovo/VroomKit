package VroomKit.garage;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Place two in the same direction to rise one block. Each half is still one recoverable item. */
final class TrackSlope extends RoadBlock {
    private static final BooleanProperty HIGH = BooleanProperty.create("high");
    private static final Map<Direction, VoxelShape> FIRST = ramp(0);
    private static final Map<Direction, VoxelShape> SECOND = ramp(8);

    TrackSlope(Properties properties) {
        super(properties, false, false);
        registerDefaultState(defaultBlockState().setValue(HIGH, false));
    }

    private static Map<Direction, VoxelShape> ramp(int start) {
        var shape = Shapes.empty();
        for (int i = 0; i < 8; i++) shape = Shapes.or(shape, box(0, 0, i * 2, 16, start + 8 - i, i * 2 + 2));
        return Shapes.rotateHorizontal(shape);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HIGH);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(HIGH) ? SECOND : FIRST).get(state.getValue(FACING));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = super.getStateForPlacement(context);
        if (state == null) return null;
        var facing = state.getValue(FACING);
        var previous = context.getLevel().getBlockState(context.getClickedPos().relative(facing.getOpposite()));
        return state.setValue(HIGH, previous.is(this) && previous.getValue(FACING) == facing && !previous.getValue(HIGH));
    }
}
