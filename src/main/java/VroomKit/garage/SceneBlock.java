package VroomKit.garage;

import VroomKit.VroomKitMod;
import VroomKit.garage.ScenePiece.Kind;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** Loose items can drop. Parts unfolded from a box remain with the original car. */
public final class SceneBlock extends HorizontalDirectionalBlock implements EntityBlock {
    static final BooleanProperty LINKED = BooleanProperty.create("linked");
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(VroomKitMod.MOD_ID);
    private static final DeferredBlock<SceneBlock> LID = register("pocket_ramp", Kind.LID);
    private static final DeferredBlock<SceneBlock> TRAY = register("light_tray", Kind.TRAY);
    private static final DeferredBlock<SceneBlock> CASE = register("display_case", Kind.CASE);
    private static final DeferredRegister<BlockEntityType<?>> TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, VroomKitMod.MOD_ID);
    public static final String MARKER_ID = "scene_marker";
    static final java.util.function.Supplier<BlockEntityType<SceneMarker>> MARKER =
            TYPES.register(MARKER_ID, () -> new BlockEntityType<>(SceneMarker::new, true, LID.get(), TRAY.get(), CASE.get()));
    private static final Map<Direction, VoxelShape> RAMPS = Shapes.rotateHorizontal(ramp());
    private static final Map<Direction, VoxelShape> CASES = Shapes.rotateHorizontal(box(.5, 0, 2, 15.5, 11, 14));
    private static final VoxelShape PLATE = box(0, 0, 0, 16, 1, 16);

    final Kind kind;

    public static void register(IEventBus bus, DeferredRegister.Items items) {
        BLOCKS.register(bus);
        TYPES.register(bus);
        items.registerSimpleBlockItem(LID);
        items.registerSimpleBlockItem(TRAY);
    }

    private static DeferredBlock<SceneBlock> register(String name, Kind kind) {
        return BLOCKS.registerBlock(name, p -> new SceneBlock(p, kind));
    }

    private SceneBlock(Properties properties, Kind kind) {
        super(properties.noOcclusion().noLootTable().strength(.5f, 4).sound(BlockSoundSets.WOOD)
                .pushReaction(PushReaction.IMMOVEABLE).lightLevel(s -> kind == Kind.TRAY && s.getValue(LIT) ? 12 : 0));
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LINKED, false).setValue(LIT, false));
    }

    static BlockState attached(ScenePiece part) {
        var block = switch (part.kind()) {
            case LID -> LID;
            case TRAY -> TRAY;
            case CASE -> CASE;
        };
        return block.get().defaultBlockState().setValue(FACING, part.facing()).setValue(LINKED, true);
    }

    private static VoxelShape ramp() {
        var shape = Shapes.empty();
        for (int i = 0; i < 8; i++) shape = Shapes.or(shape, box(0, 0, i * 2, 16, 8 - i, i * 2 + 2));
        return shape;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LINKED, LIT);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (kind) {
            case LID -> RAMPS.get(state.getValue(FACING));
            case CASE -> CASES.get(state.getValue(FACING));
            case TRAY -> PLATE;
        };
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (kind == Kind.CASE || !context.getLevel().getBlockState(context.getClickedPos()).isAir()) return null;
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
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

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                          Player player, BlockHitResult hit) {
        if (kind != Kind.CASE || !state.getValue(LINKED) || !player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer owner && level.getBlockEntity(pos) instanceof SceneMarker marker) {
            marker.inspect(owner);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                                   ItemStack tool, boolean harvest, FluidState fluid) {
        if (!state.getValue(LINKED)) return super.onDestroyedByPlayer(state, level, pos, player, tool, harvest, fluid);
        if (player instanceof ServerPlayer owner) owner.sendOverlayMessage(Component.translatable("vroomkit.scene.fixed"));
        return false;
    }

    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return state.getValue(LINKED) || kind == Kind.CASE ? List.of() : List.of(new ItemStack(this));
    }

    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state,
                                                  boolean includeData, Player player) {
        return state.getValue(LINKED) || kind == Kind.CASE ? ItemStack.EMPTY : new ItemStack(this);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SceneMarker(pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                            BlockEntityType<T> type) {
        if (level.isClientSide() || kind != Kind.TRAY || type != MARKER.get()) return null;
        return (world, pos, current, marker) -> ((SceneMarker) marker).tickTray(current);
    }
}
