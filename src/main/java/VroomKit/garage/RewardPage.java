package VroomKit.garage;

import VroomKit.Handbook;
import VroomKit.challenge.RewardReport;
import VroomKit.challenge.RewardReport.Kind;
import VroomKit.challenge.RewardReport.Notice;
import VroomKit.challenge.Studio;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import static VroomKit.garage.Pages.ready;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static net.minecraft.commands.arguments.IntegerArgument.getInteger;
import static net.minecraft.commands.arguments.IntegerArgument.integer;
import static net.minecraft.commands.arguments.StringArgument.getString;
import static net.minecraft.commands.arguments.StringArgument.word;

public final class RewardPage {
    private RewardPage() {}

    public static LiteralArgumentBuilder<CommandSourceStack> commands() {
        return literal("rewards")
                .executes(c -> open(c.getSource().getPlayerOrException(), 0))
                .then(literal("history").then(argument("index", integer(0)).executes(c ->
                        show(c.getSource().getPlayerOrException(), history -> history.page(getInteger(c, "index"), Notice.NONE)))))
                .then(literal("record").then(argument("id", word()).executes(c ->
                        show(c.getSource().getPlayerOrException(), history -> history.select(
                                UUID.fromString(getString(c, "id")), Notice.NONE)))))
                .then(literal("claim").then(argument("revision", word()).then(argument("run", word()).executes(c ->
                        claim(c.getSource().getPlayerOrException(), getString(c, "revision"), getString(c, "run"))))))
                .then(argument("page", integer(0)).executes(c -> open(c.getSource().getPlayerOrException(),
                        getInteger(c, "page")))
                        .then(argument("revision", word()).then(argument("parcel", word())
                                .then(argument("line", integer(-1, 255)).then(argument("count", integer(1, 256))
                                        .executes(c -> take(c.getSource().getPlayerOrException(),
                                                getString(c, "revision"), getString(c, "parcel"),
                                                getInteger(c, "line"), getInteger(c, "count"))))))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> challenge() {
        return literal("challenge")
                .executes(c -> GuideBook.browse(c.getSource().getPlayerOrException(), -1, 0))
                .then(argument("stage", integer(0)).then(argument("turns", integer(0, 3)).executes(c ->
                        GuideBook.browse(c.getSource().getPlayerOrException(), getInteger(c, "stage"), getInteger(c, "turns")))));
    }

    private static int claim(ServerPlayer player, String revision, String id) {
        if (!ready(player) || !LocalRules.challenges(player)) return 0;
        try {
            var run = UUID.fromString(id);
            int left = new Inbox(player).claimRun(UUID.fromString(revision), run);
            var notice = left < 0 ? Notice.STALE : left == 0 ? Notice.RECEIVED : Notice.SPACE;
            return show(player, history -> history.select(run, notice));
        } catch (IllegalArgumentException malformed) {
            return 0;
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
            return 0;
        }
    }

    private static int take(ServerPlayer player, String revision, String id, int line, int count) {
        if (!ready(player) || !LocalRules.challenges(player)) return 0;
        try {
            var parcel = UUID.fromString(id);
            var result = new Inbox(player).claim(UUID.fromString(revision), parcel, line, count);
            var notice = result == null ? Notice.STALE : result.remaining() == 0 ? Notice.RECEIVED : Notice.SPACE;
            return show(player, history -> history.select(parcel, notice));
        } catch (IllegalArgumentException malformed) {
            return 0;
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
            return 0;
        }
    }

    private static RewardReport read(ServerPlayer player, Function<RewardHistory, RewardReport> select) {
        var mode = LocalRules.mode(player);
        if (mode.freePlay()) return RewardReport.empty(mode, Kind.EMPTY);
        try {
            var ledger = new SeriesLedger(player);
            return select.apply(new RewardHistory(ledger.account(), CourseJournal.latest(player), mode, ledger.album()));
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
            return RewardReport.empty(mode, Kind.REVIEW);
        }
    }

    public static int handbook(ServerPlayer player, String version) {
        if (!ready(player)) return 0;
        Placement.stop(player.level().getServer());
        var report = read(player, history -> history.page(0, Notice.NONE));
        Studio project = null;
        if (!report.mode().freePlay()) {
            try {
                project = StudioPage.featured(player);
            } catch (WorldFile.Fault fault) {
                CourseJournal.report(player, fault);
            }
        }
        PacketDistributor.sendToPlayer(player, new Handbook(version, report, project));
        return 1;
    }

    static int open(ServerPlayer player, int page) {
        return show(player, history -> history.pending(page));
    }

    static void finish(ServerPlayer player) {
        if (!DriveServer.allowed(player) || player.containerMenu != player.inventoryMenu) return;
        PacketDistributor.sendToPlayer(player, read(player, history -> history.page(0, Notice.FINISH)));
    }

    private static int show(ServerPlayer player, Function<RewardHistory, RewardReport> select) {
        if (!ready(player) || !LocalRules.challenges(player)) return 0;
        try {
            PacketDistributor.sendToPlayer(player, read(player, select));
            return 1;
        } catch (IllegalArgumentException malformed) {
            return 0;
        }
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("vroomkit.rewards." + key, args);
    }
}
