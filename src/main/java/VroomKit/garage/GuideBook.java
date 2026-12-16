package VroomKit.garage;

import VroomKit.challenge.CourseBook.*;
import VroomKit.challenge.Official;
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

    private static final Map<MinecraftServer, Official> SELECTED = new IdentityHashMap<>();

    private record Ticket(ServerPlayer owner, ServerLevel level, int slot, ItemStack book, UUID token, BlockPos origin,
                          Official stage, int expires) {
        boolean held() {
            return owner.level() == level && owner.getInventory().getSelectedSlot() == slot
                    && owner.getMainHandItem() == book && book.getItem() instanceof GuideBook && DriveServer.allowed(owner)
                    && owner.containerMenu == owner.inventoryMenu;
        }
    }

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
        } else if (DriveServer.loaned(player)) {
            DriveServer.withdraw(player);
        } else if (DriveServer.busy(player)) {
            player.sendOverlayMessage(CarKit.message("deployed"));
        } else if (!LocalRules.challenges(player)) {
            PENDING.remove(player.level().getServer());
        } else if (player.isShiftKeyDown()) {
            RewardPage.open(player, 0);
        } else {
            survey(player, origin, 0, SELECTED.getOrDefault(player.level().getServer(), Official.C01));
        }
    }

    private static void survey(ServerPlayer player, BlockPos origin, int turns, Official stage) {
        var level = player.level();
        var token = UUID.randomUUID();
        var server = level.getServer();
        SELECTED.put(server, stage);
        var even = Check.CLEAR;
        var odd = Check.CLEAR;
        if (origin != null) {
            even = CourseSite.at(origin, 0, stage).inspect(player, null, true);
            odd = CourseSite.at(origin, 1, stage).inspect(player, null, true);
        }
        PENDING.put(server, new Ticket(player, level, player.getInventory().getSelectedSlot(),
                player.getMainHandItem(), token, origin, stage, server.getTickCount() + 2400));
        PacketDistributor.sendToPlayer(player, new Survey(token, origin, even, odd, turns, CourseJournal.rewarding(player), stage));
    }

    static void choose(ServerPlayer player, Choice choice) {
        var server = player.level().getServer();
        var ticket = PENDING.get(server);
        if (ticket == null || ticket.owner != player || !ticket.token.equals(choice.token())) return;
        PENDING.remove(server);
        if (choice.action() == Action.CLOSE || !LocalRules.challenges(player)) return;
        if (!ticket.held() || server.getTickCount() > ticket.expires || DriveServer.busy(player)
                || choice.turns() < 0 || choice.turns() > 3) {
            player.sendOverlayMessage(Component.translatable("vroomkit.course.expired"));
            return;
        }
        if (choice.action() == Action.NEXT || choice.action() == Action.PREVIOUS) {
            int delta = choice.action() == Action.NEXT ? 1 : -1;
            survey(player, ticket.origin, choice.turns(), ticket.stage.page(delta));
            return;
        }
        if (ticket.origin == null) {
            if (choice.action() == Action.COPY) StudioPage.example(player, ticket.stage);
            return;
        }
        var site = CourseSite.at(ticket.origin, choice.turns(), ticket.stage);
        if (choice.action() == Action.CHECK || !site.inspect(player, null, true).clear()) {
            survey(player, ticket.origin, choice.turns(), ticket.stage);
            return;
        }
        if (choice.action() == Action.PLACE) DriveServer.borrow(player, site);
    }

    static void close(ServerPlayer player) {
        var server = player.level().getServer();
        var ticket = PENDING.get(server);
        if (ticket != null && ticket.owner == player) PENDING.remove(server);
    }

    static void stop(MinecraftServer server) {
        PENDING.remove(server);
        SELECTED.remove(server);
    }
}
