package VroomKit.garage;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public final class SpanItem extends Item {
    public SpanItem(Properties p) { super(p); }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player && context.getHand() == InteractionHand.MAIN_HAND) {
            if (context.getClickedFace() != Direction.UP) player.sendOverlayMessage(Placement.text("top"));
            else Placement.pin(player, context.getClickedPos().above());
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer owner && hand == InteractionHand.MAIN_HAND) {
            Placement.stop(owner.level().getServer());
            owner.sendOverlayMessage(Placement.text("aim"));
        }
        return InteractionResult.SUCCESS;
    }
}
