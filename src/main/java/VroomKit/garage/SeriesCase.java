package VroomKit.garage;

import VroomKit.challenge.Starbridge;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** A box in inventory is only a reference to a paid award in this save. */
final class SeriesCase extends Item {
    SeriesCase(Properties p) { super(p); }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return use(context.getLevel(), context.getPlayer(), context.getHand());
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer owner) {
            if (hand == InteractionHand.MAIN_HAND) SeriesPage.preview(owner, id(player.getMainHandItem()));
            else owner.sendOverlayMessage(CarKit.message("offhand"));
        }
        return InteractionResult.SUCCESS;
    }

    static UUID id(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getCompoundOrEmpty("vroomkit");
        if (!Starbridge.POOL.equals(data.getStringOr("pool", ""))) return null;
        try {
            return UUID.fromString(data.getStringOr("case", ""));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    static ItemStack sealed(UUID id) {
        var stack = new ItemStack(CarKit.CASE.get());
        var tag = new CompoundTag();
        tag.putString("case", id.toString());
        tag.putString("pool", Starbridge.POOL);
        var data = new CompoundTag();
        data.put("vroomkit", tag);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }
}
