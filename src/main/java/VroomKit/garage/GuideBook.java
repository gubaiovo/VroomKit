package VroomKit.garage;

import VroomKit.challenge.CourseBook.*;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;

/** One short-lived site selection per private host. The reusable book holds no transferable rights. */
final class GuideBook extends Item {
    private static final Map<MinecraftServer, Ticket> PENDING = new IdentityHashMap<>();
    private static final Map<MinecraftServer, Placed> ACTIVE = new IdentityHashMap<>();

    private record Ticket(ServerPlayer owner, ServerLevel level, int slot, UUID token, BlockPos origin, int expires) {
        boolean held() {
            return owner.level() == level && owner.getInventory().getSelectedSlot() == slot
                    && owner.getMainHandItem().getItem() instanceof GuideBook && DriveServer.allowed(owner)
                    && owner.containerMenu == owner.inventoryMenu;
        }
    }

    private record Placed(Ticket ticket, CourseSite site) {}

    GuideBook(Properties properties) { super(properties); }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            open(player, context.getHand(), context.getClickedFace() == Direction.UP
                    ? context.getClickedPos().above() : null);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer owner) open(owner, hand, null);
        return InteractionResult.SUCCESS;
    }

    private static void open(ServerPlayer player, InteractionHand hand, BlockPos origin) {
        if (hand != InteractionHand.MAIN_HAND) {
            player.sendOverlayMessage(CarKit.message("offhand"));
        } else if (!DriveServer.allowed(player)) {
            player.sendOverlayMessage(CarKit.message("local"));
        } else if (active(player)) {
            close(player, true);
        } else if (DriveServer.busy(player)) {
            player.sendOverlayMessage(CarKit.message("deployed"));
        } else {
            survey(player, origin, 0);
        }
    }

    private static void survey(ServerPlayer player, BlockPos origin, int turns) {
        var level = player.level();
        var token = UUID.randomUUID();
        var server = level.getServer();
        PENDING.remove(server);
        var even = Check.CLEAR;
        var odd = Check.CLEAR;
        if (origin != null) {
            even = new CourseSite(origin, 0).inspect(player, null, true);
            odd = new CourseSite(origin, 1).inspect(player, null, true);
            PENDING.put(server, new Ticket(player, level, player.getInventory().getSelectedSlot(),
                    token, origin, server.getTickCount() + 2400));
        }
        PacketDistributor.sendToPlayer(player, new Survey(token, origin, even, odd, turns));
    }

    static void choose(ServerPlayer player, Choice choice) {
        var server = player.level().getServer();
        var ticket = PENDING.get(server);
        if (ticket == null || ticket.owner != player || !ticket.token.equals(choice.token())) return;
        PENDING.remove(server);
        if (choice.action() == Action.CLOSE) return;
        if (!ticket.held() || server.getTickCount() > ticket.expires || DriveServer.busy(player)
                || choice.turns() < 0 || choice.turns() > 3) {
            player.sendOverlayMessage(Component.translatable("vroomkit.course.expired"));
            return;
        }
        var site = new CourseSite(ticket.origin, choice.turns());
        if (choice.action() == Action.CHECK || !site.inspect(player, null, true).clear()) {
            survey(player, ticket.origin, choice.turns());
            return;
        }
        ACTIVE.put(server, new Placed(ticket, site));
        PacketDistributor.sendToPlayer(player, new Site(site.origin(), site.turns()));
    }

    static boolean active(ServerPlayer player) {
        var run = ACTIVE.get(player.level().getServer());
        return run != null && run.ticket.owner == player;
    }

    static void tick(MinecraftServer server) {
        var run = ACTIVE.get(server);
        if (run == null) return;
        var player = run.ticket.owner;
        if (!run.ticket.held() || !run.site.inspect(player, null, false).clear()) {
            close(player, true);
            player.sendOverlayMessage(Component.translatable("vroomkit.course.closed"));
        }
    }

    static void close(ServerPlayer player, boolean notify) {
        var server = player.level().getServer();
        var ticket = PENDING.get(server);
        if (ticket != null && ticket.owner == player) PENDING.remove(server);
        if (active(player)) {
            ACTIVE.remove(server);
            if (notify) PacketDistributor.sendToPlayer(player, new Site(null, 0));
        }
    }

    static void stop(MinecraftServer server) {
        PENDING.remove(server);
        ACTIVE.remove(server);
    }
}
