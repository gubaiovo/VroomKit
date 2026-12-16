package VroomKit.garage;

import VroomKit.challenge.SeriesResult;
import VroomKit.challenge.Starbridge;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import static VroomKit.garage.Pages.*;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static net.minecraft.commands.arguments.StringArgument.getString;
import static net.minecraft.commands.arguments.StringArgument.word;

public final class SeriesPage {
    private SeriesPage() {}

    private static final Map<MinecraftServer, Ticket> OFFERS = new IdentityHashMap<>();
    private record Ticket(ServerPlayer owner, ServerLevel level, ItemStack held, UUID box, InventoryCommit batch,
                          String receipt, int expires) {}

    public static LiteralArgumentBuilder<CommandSourceStack> commands() {
        return literal("album").executes(c -> album(c.getSource().getPlayerOrException()))
                .then(literal("open").then(argument("token", word()).executes(c ->
                        confirm(c.getSource().getPlayerOrException(), getString(c, "token")))));
    }

    static void stop(MinecraftServer server) { OFFERS.remove(server); }

    static void preview(ServerPlayer player, UUID box) {
        if (!ready(player) || !LocalRules.challenges(player)) return;
        var server = player.level().getServer();
        stop(server);
        if (box == null || !Starbridge.available()) {
            player.sendSystemMessage(text("unavailable"));
            return;
        }
        try {
            var ledger = new SeriesLedger(player);
            if (!ledger.sealed(box) || !ItemStack.matches(player.getMainHandItem(), SeriesCase.sealed(box))) {
                player.sendSystemMessage(text("unknown"));
                return;
            }
            var body = new ArrayList<DialogBody>();
            var buttons = new ArrayList<ActionButton>();
            var candidates = ledger.album().available();
            body.add(line(text("chance", candidates.size(), text("odds." + candidates.size())).withColor(GOLD)));
            for (var prize : candidates) body.add(line(text("option", name(prize), prize.count)));
            var batch = ledger.prepare(box, UUID.randomUUID());
            if (batch == null) {
                body.add(line(text("missing").withColor(GOLD)));
                body.add(line(Component.translatable("vroomkit.guide.recipe.series_key")));
                buttons.add(run(text("album"), "album"));
            } else {
                OFFERS.put(server, new Ticket(player, player.level(), player.getMainHandItem(), box, batch,
                        ledger.album().receipt(), server.getTickCount() + 1200));
                body.add(line(text("cost")));
                buttons.add(run(text("open").withColor(MINT), "album open " + batch.id()));
            }
            buttons.add(run(RewardPage.text("home"), ""));
            Pages.open(player, text("box").withColor(MINT), body, buttons);
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
        }
    }

    private static int confirm(ServerPlayer player, String token) {
        if (!ready(player) || !LocalRules.challenges(player)) return 0;
        var server = player.level().getServer();
        var ticket = OFFERS.get(server);
        try {
            var operation = UUID.fromString(token);
            var ledger = new SeriesLedger(player);
            var last = ledger.album().previous(operation);
            if (last != null) {
                player.sendSystemMessage(text("previous", name(last.prize()), last.prize().count));
                return 1;
            }
            if (ticket == null || ticket.owner() != player || ticket.level() != player.level()
                    || ticket.expires() < server.getTickCount() || !operation.equals(ticket.batch().id())
                    || player.getMainHandItem() != ticket.held()) {
                player.sendSystemMessage(text("stale"));
                return 0;
            }
            stop(server);
            var draw = ledger.open(ticket.box(), ticket.batch(), ticket.receipt());
            if (draw == null) {
                player.sendSystemMessage(text("stale"));
                return 0;
            }
            PacketDistributor.sendToPlayer(player, new SeriesResult(draw.prize()));
            return 1;
        } catch (IllegalArgumentException invalid) {
            return 0;
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
            return 0;
        }
    }

    private static int album(ServerPlayer player) {
        if (!ready(player) || !LocalRules.challenges(player)) return 0;
        try {
            var album = new SeriesLedger(player).album();
            var entries = new ArrayList<DialogBody>();
            var obtained = EnumSet.noneOf(Starbridge.class);
            for (var d : album.draws()) obtained.add(d.prize());
            entries.add(line(text("count", obtained.size(), Starbridge.ALL.size()).withColor(GOLD)));
            for (var prize : Starbridge.ALL) {
                var known = obtained.contains(prize);
                entries.add(line(text(known ? "known" : "new", name(prize), prize.count)
                        .withColor(known ? MINT : 0xC7D0D6)));
            }
            entries.add(line(text("source")));
            entries.add(line(text("cycle", album.available().size())));
            if (!album.draws().isEmpty()) entries.add(line(text("latest", name(album.draws().getLast().prize()))));
            var actions = new ArrayList<ActionButton>();
            if (!new Inbox(player).account().waiting().isEmpty()) actions.add(run(RewardPage.text("title"), "rewards"));
            actions.add(run(RewardPage.text("home"), ""));
            Pages.open(player, text("album").withColor(MINT), entries, actions);
            return 1;
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
            return 0;
        }
    }

    static Component name(Starbridge prize) {
        return prize.car() ? RewardPage.text(prize.item) : Component.translatable("item.vroomkit." + prize.item);
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("vroomkit.series." + key, args);
    }
}
