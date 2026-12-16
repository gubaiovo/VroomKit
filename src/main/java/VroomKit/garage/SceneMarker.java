package VroomKit.garage;

import VroomKit.motion.Tuning;
import VroomKit.workshop.Appearance;
import VroomKit.workshop.Shell;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

/** Disk stores a placement reference. The client receives only the derived display and caption. */
public final class SceneMarker extends BlockEntity {
    private final StopLight lamp = new StopLight();
    private Vehicle.Id car;
    private UUID seal;
    private boolean verified;
    private CompoundTag image = new CompoundTag();
    private ItemStack model = ItemStack.EMPTY;
    private String code = "";
    private String title = "";
    private String author = "";
    private String series = "starter";

    SceneMarker(BlockPos pos, BlockState state) {
        super(SceneBlock.MARKER.get(), pos, state);
    }

    public ItemStack model() { return model; }
    public String code() { return code; }
    public String title() { return title; }
    public String author() { return author; }
    public String series() { return series; }

    void bind(ScenePiece part) {
        car = part.car();
        seal = part.seal();
        setChanged();
    }

    private ScenePiece reference() {
        var state = getBlockState();
        if (car == null || seal == null || level == null || !state.getValue(SceneBlock.LINKED)) return null;
        var block = (SceneBlock) state.getBlock();
        return new ScenePiece(car, block.kind, level.dimension().identifier().toString(), worldPosition,
                state.getValue(SceneBlock.FACING), seal);
    }

    boolean matches(ScenePiece part) {
        return part.equals(reference());
    }

    @Override public void onLoad() {
        super.onLoad();
        refresh();
    }

    void inspect(ServerPlayer player) {
        if (!Pages.ready(player) || player.level() != level
                || !player.isWithinBlockInteractionRange(worldPosition, 0)) return;
        var part = reference();
        if (part != null && part.kind() == ScenePiece.Kind.CASE) {
            try {
                var garage = GarageData.open(player.level().getServer());
                var vehicle = garage.linked(part).filter(v -> v.owner().equals(player.getUUID()));
                if (vehicle.isPresent()) {
                    new GarageDialogs(player, garage, CollectionPage.creative(player)).vehicle(vehicle.get());
                    return;
                }
            } catch (GarageData.Unavailable ignored) {
                // The caption alone cannot authorize access to a vehicle.
            }
        }
        player.sendOverlayMessage(SceneActions.text("stale"));
    }

    void refresh() {
        if (!(level instanceof ServerLevel world)) return;
        var part = reference();
        verified = false;
        image = new CompoundTag();
        if (part == null) return;
        try {
            var linked = GarageData.open(world.getServer()).linked(part);
            if (linked.isEmpty()) return;
            verified = true;
            if (part.kind() != ScenePiece.Kind.CASE) return;
            var vehicle = linked.get();
            var spec = vehicle.spec();
            image.putString("title", vehicle.name());
            image.putString("series", vehicle.series());
            image.putString("author", vehicle.plate().author());
            image.putString("code", vehicle.id().shortCode());
            image.putString("paint", GarageDialogs.colorId(spec.paint()));
            image.putInt("tuning", spec.tuning().code());
            image.putIntArray("pieces", spec.body().packed());
            world.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        } catch (GarageData.Unavailable ignored) {
            // Leave the real block in place. A missing garage must never create a replacement car.
        }
    }

    void tickTray(BlockState state) {
        if (!(level instanceof ServerLevel world)) return;
        boolean linked = state.getValue(SceneBlock.LINKED);
        boolean stopped = (!linked || verified) && DriveServer.parkedOn(world, worldPosition, linked ? car : null);
        boolean lit = lamp.update(stopped);
        if (state.getValue(LIT) != lit) world.setBlock(worldPosition, state.setValue(LIT, lit), Block.UPDATE_CLIENTS);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (car != null && seal != null) {
            output.putString("car", car.value());
            output.putString("seal", seal.toString());
        }
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        car = null;
        seal = null;
        model = ItemStack.EMPTY;
        try {
            if (input.getIntArray("pieces").isPresent()) {
                var tuning = Tuning.decode(input.getIntOr("tuning", input.getIntOr("tires", 0)));
                var body = Shell.unpack(input.getIntArray("pieces").orElseThrow(), tuning.board()).checked();
                var look = new Appearance(body, input.getStringOr("paint", "amber"), tuning, 0);
                model = look.model().create();
                code = input.getStringOr("code", "");
                title = input.getStringOr("title", "");
                series = input.getStringOr("series", "starter");
                author = input.getStringOr("author", "");
            } else if (getBlockState().getValue(SceneBlock.LINKED)) {
                car = new Vehicle.Id(input.getStringOr("car", ""));
                seal = UUID.fromString(input.getStringOr("seal", ""));
            }
        } catch (IllegalArgumentException invalid) {
            car = null;
            seal = null;
        }
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return image.copy(); }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
