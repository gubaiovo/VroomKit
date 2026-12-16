package VroomKit.garage;

import VroomKit.challenge.CourseBook.*;
import VroomKit.challenge.Official;
import VroomKit.challenge.Footprint;
import VroomKit.challenge.Footprint.Edge;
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

    private record Selection(Official stage, int turns, Check even, Check odd) {
        Selection(Official stage, int turns) { this(stage, turns, Check.CLEAR, Check.CLEAR); }

        Selection turn(int rotation) { return new Selection(stage, rotation, even, odd); }
    }
    private static final Map<MinecraftServer, Selection> SELECTED = new IdentityHashMap<>();

    private record Ticket(ServerPlayer owner, ServerLevel level, int slot, ItemStack book, UUID token, BlockPos origin,
                          Official stage, Edge edge, int expires) {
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
            var choice = selected(player);
            survey(player, origin, choice.turns, choice.stage);
        }
    }

    private static Selection selected(ServerPlayer player) {
        var known = SELECTED.get(player.level().getServer());
        if (known != null) return known;
        try {
            var last = CourseJournal.latest(player);
            if (last != null) return new Selection(Official.find(last.manifest().id(), last.manifest().version()), last.turns());
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
        }
        return new Selection(Official.C01, 0);
    }

    static int browse(ServerPlayer player, int index, int turns) {
        if (!Pages.ready(player) || !LocalRules.challenges(player) || index >= Official.ALL.size()) return 0;
        Placement.stop(player.level().getServer());
        var choice = index < 0 ? selected(player) : new Selection(Official.ALL.get(index), turns);
        survey(player, null, choice.turns, choice.stage);
        return 1;
    }

    private static void survey(ServerPlayer player, BlockPos origin, int turns, Official stage) {
        var area = Footprint.of(stage.layout(turns));
        var edge = origin == null ? Edge.NORTH
                : area.near(player.getX() - origin.getX() - .5, player.getZ() - origin.getZ() - .5);
        survey(player, origin, turns, stage, edge, null);
    }

    private static void survey(ServerPlayer player, BlockPos origin, int turns, Official stage, Edge edge, UUID previous) {
        var level = player.level();
        var token = UUID.randomUUID();
        var server = level.getServer();
        // In the catalog the previous checks are a hint only. Starting always requires a new site ticket.
        var selection = SELECTED.get(server);
        if (origin != null) {
            selection = new Selection(stage, turns, CourseSite.at(origin, 0, stage, edge).preview(player, origin),
                    CourseSite.at(origin, 1, stage, edge).preview(player, origin));
        } else if (selection == null || selection.stage != stage) selection = new Selection(stage, turns);
        else selection = selection.turn(turns);
        SELECTED.put(server, selection);
        PENDING.put(server, new Ticket(player, level, player.getInventory().getSelectedSlot(),
                player.getMainHandItem(), token, origin, stage, edge, server.getTickCount() + 2400));
        PacketDistributor.sendToPlayer(player, new Survey(token, origin, selection.even, selection.odd, turns,
                CourseJournal.rewarding(player), stage, edge, previous));
    }

    static void choose(ServerPlayer player, Choice choice) {
        var server = player.level().getServer();
        var ticket = PENDING.get(server);
        if (ticket == null || ticket.owner != player || !ticket.token.equals(choice.token())) return;
        PENDING.remove(server);
        if (!LocalRules.challenges(player)) return;
        if (ticket.level != player.level() || !DriveServer.allowed(player) || player.containerMenu != player.inventoryMenu
                || ticket.origin != null && !ticket.held() || server.getTickCount() > ticket.expires || DriveServer.busy(player)
                || choice.turns() < 0 || choice.turns() > 3) {
            player.sendOverlayMessage(Component.translatable("vroomkit.course.expired"));
            return;
        }
        SELECTED.computeIfPresent(server, (key, selection) -> selection.turn(choice.turns()));
        if (choice.action() == Action.CLOSE) return;
        if (choice.action() == Action.BACK && ticket.origin != null) {
            survey(player, null, choice.turns(), ticket.stage);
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
        var site = CourseSite.at(ticket.origin, choice.turns(), ticket.stage, ticket.edge);
        if (choice.action() == Action.PLACE && site.inspect(player, null, ticket.origin).clear()) {
            DriveServer.borrow(player, site);
        } else {
            var edge = choice.action() == Action.EDGE ? ticket.edge.next(false) : ticket.edge;
            boolean updating = choice.action() == Action.EDGE || choice.action() == Action.UPDATE;
            survey(player, ticket.origin, choice.turns(), ticket.stage, edge, updating ? ticket.token : null);
        }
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
