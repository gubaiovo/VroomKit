package VroomKit.garage;

import VroomKit.challenge.Discovery;
import VroomKit.ride.RideKind;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The packed toy stays in its inventory slot. Deploying or leaving never creates an extra item. */
final class RideKit extends Item {
    final RideKind kind;
    private final Map<ServerPlayer, Integer> warned = new WeakHashMap<>();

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
        if (Discovery.forSource("vroomkit:" + kind.id) != null) lines.accept(text("unique"));
    }

    @Override public boolean onDroppedByPlayer(ItemStack item, Player player) {
        if (!(player instanceof ServerPlayer owner)) return true;
        var bag = owner.getInventory();
        if (RideServer.active(owner) != null) {
            owner.connection.send(new ClientboundSetPlayerInventoryPacket(bag.getSelectedSlot(), item.copy()));
            owner.sendOverlayMessage(text("onboard_drop"));
            return false;
        }
        if (player.isCreative() || Discovery.forSource("vroomkit:" + kind.id) == null) return true;
        if (bag.getNonEquipmentItems().stream().filter(s -> s.is(this)).count() > 1 || owner.getOffhandItem().is(this)) {
            return true;
        }
        var last = warned.remove(owner);
        if (last != null && owner.tickCount - last <= 60) return true;
        warned.put(owner, owner.tickCount);
        owner.connection.send(new ClientboundSetPlayerInventoryPacket(bag.getSelectedSlot(), item.copy()));
        owner.sendOverlayMessage(text("last"));
        return false;
    }

    private void launch(ServerPlayer player, InteractionHand hand) {
        var hit = getPlayerPOVHitResult(player.level(), player, ClipContext.Fluid.SOURCE_ONLY);
        if (hand == InteractionHand.MAIN_HAND && hit.getType() == HitResult.Type.BLOCK) {
            RideServer.start(player, this, hit.getBlockPos().above());
        } else player.sendOverlayMessage(text(kind.id + ".use"));
    }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            if (kind == RideKind.BOAT) launch(player, context.getHand());
            else if (context.getHand() != InteractionHand.MAIN_HAND || context.getClickedFace() != Direction.UP) {
                player.sendOverlayMessage(text(kind.id + ".use"));
            } else {
                RideServer.start(player, this, context.getClickedPos().above());
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer owner) {
            if (kind == RideKind.BOAT) launch(owner, hand);
            else owner.sendOverlayMessage(text(kind.id + ".use"));
        }
        return InteractionResult.SUCCESS;
    }
}
