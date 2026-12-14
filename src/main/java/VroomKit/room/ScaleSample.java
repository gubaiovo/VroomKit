package VroomKit.room;

import VroomKit.VroomKitMod;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static VroomKit.room.RoomPlan.BODY_HEIGHT;
import static VroomKit.room.RoomSite.error;

/** A temporary vanilla display. It has no inventory, hitbox or saved vehicle identity. */
public final class ScaleSample extends Display.ItemDisplay {
    private ScaleSample(ServerLevel level, Vec3 center, ItemStackTemplate model) {
        super(EntityTypes.ITEM_DISPLAY, level);
        Objects.requireNonNull(getSlot(0)).set(model.create());
        snapTo(center);
    }

    public static ItemStackTemplate model() {
        return model("scale_sample");
    }

    public static ItemStackTemplate model(String path) {
        var id = Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, path);
        return new ItemStackTemplate(Items.PAPER,
                DataComponentPatch.builder().set(DataComponents.ITEM_MODEL, id).build());
    }

    static double show(RoomSite site) throws CommandSyntaxException {
        return show(site, model());
    }

    public static double preview(ServerPlayer player, BlockPos pos, ItemStackTemplate model) throws CommandSyntaxException {
        var site = new RoomSite(player.level(), pos);
        site.requireLoaded(player, true);
        return show(site, model);
    }

    private static double show(RoomSite site, ItemStackTemplate model) throws CommandSyntaxException {
        var level = site.level();
        var pos = site.origin();
        if (level.getBlockState(pos).isAir() || !level.getFluidState(pos).isEmpty()
                || !level.getBlockState(pos.above()).isAir()) throw error("support");
        double height = new RoomProbes(level, pos).surface();
        if (height <= 0 || height > 1) throw error("support");

        var center = Vec3.atBottomCenterOf(pos).add(0, height + BODY_HEIGHT / 2, 0);
        for (var old : level.getEntitiesOfClass(ScaleSample.class, new AABB(pos).inflate(1))) {
            if (old.distanceToSqr(center) < 0.01) old.discard();
        }
        if (!level.addFreshEntity(new ScaleSample(level, center, model))) throw error("support");
        return pos.getY() + height;
    }

    @Override
    public void tick() {
        super.tick();
        if (tickCount >= 600) discard();
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
