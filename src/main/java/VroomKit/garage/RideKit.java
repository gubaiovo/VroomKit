package VroomKit.garage;

import VroomKit.ride.RideKind;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The packed toy stays in its inventory slot. Deploying or leaving never creates an extra item. */
final class RideKit extends Item {
    final RideKind kind;

    static void register(DeferredRegister.Items items) {
        for (var kind : RideKind.values()) {
            items.registerItem(kind.id, p -> new RideKit(p, kind), p -> p.stacksTo(1));
        }
    }

    private RideKit(Properties properties, RideKind kind) {
        super(properties);
        this.kind = kind;
    }

    static Component text(String key, Object... args) {
        return Component.translatable("vroomkit.ride." + key, args);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                          Consumer<Component> lines, TooltipFlag flags) {
        lines.accept(text(kind.id + ".use"));
    }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            if (context.getHand() != InteractionHand.MAIN_HAND || context.getClickedFace() != Direction.UP) {
                player.sendOverlayMessage(text(kind.id + ".use"));
            } else {
                RideServer.start(player, this, context.getClickedPos().above());
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer owner) owner.sendOverlayMessage(text(kind.id + ".use"));
        return InteractionResult.SUCCESS;
    }
}
