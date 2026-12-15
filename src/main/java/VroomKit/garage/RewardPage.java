package VroomKit.garage;

import VroomKit.Handbook;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import static VroomKit.garage.Pages.*;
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
                .then(argument("page", integer(0)).executes(c -> open(c.getSource().getPlayerOrException(),
                        getInteger(c, "page")))
                        .then(argument("revision", word()).then(argument("parcel", word())
                                .then(argument("line", integer(-1, 255)).then(argument("count", integer(1, 256))
                                        .executes(c -> take(c.getSource().getPlayerOrException(), getInteger(c, "page"),
                                                getString(c, "revision"), getString(c, "parcel"),
                                                getInteger(c, "line"), getInteger(c, "count"))))))));
    }

    private static int take(ServerPlayer player, int page, String revision, String id, int line, int count) {
        if (!ready(player) || !LocalRules.challenges(player)) return 0;
        try {
            var inbox = new Inbox(player);
            var result = inbox.claim(UUID.fromString(revision), UUID.fromString(id), line, count);
            if (result != null && result.remaining() == 0 && inbox.account().waiting().isEmpty()) {
                player.sendSystemMessage(text("done"));
                return 1;
            }
            return show(player, page, inbox.account(), result == null ? text("stale") : text("space"));
        } catch (IllegalArgumentException malformed) {
            return 0;
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
            return 0;
        }
    }

    public static int handbook(ServerPlayer player, String version) {
        if (!ready(player)) return 0;
        Placement.stop(player.level().getServer());
        var mode = LocalRules.mode(player);
        int waiting = 0;
        try {
            if (!mode.freePlay()) waiting = new Inbox(player).account().waiting().size();
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
        }
        PacketDistributor.sendToPlayer(player, new Handbook(version, waiting, mode));
        return 1;
    }

    static int open(ServerPlayer player, int page) {
        if (!ready(player) || !LocalRules.challenges(player)) return 0;
        try {
            return show(player, page, new Inbox(player).account(), null);
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
            return 0;
        }
    }

    private static int show(ServerPlayer player, int page, Inbox.Account account, Component message) {
        var pending = account.waiting();
        var body = new ArrayList<DialogBody>();
        var buttons = new ArrayList<ActionButton>();
        if (pending.isEmpty()) {
            body.add(line(text("empty")));
            buttons.add(run(text("home"), ""));
        } else {
            int index = Math.min(page, pending.size() - 1);
            var current = pending.get(index);
            String args = "rewards " + index + " " + account.revision() + " " + current.id() + " ";
            body.add(line(text("source", index + 1, pending.size(), current.id().toString().substring(0, 8)).withColor(GOLD)));
            if (message != null) body.add(line(message));
            var list = new ArrayList<Component>();
            for (var item : current.lines()) {
                if (item.remaining() == 0) continue;
                var name = current.isCar(item.item()) ? text(item.item()) : current.stack(item.item()).getHoverName();
                list.add(text("line", name, item.remaining()));
            }
            for (int i = 0; i < list.size(); i += 2) {
                var row = Component.empty().append(list.get(i));
                if (i + 1 < list.size()) row.append("    ·    ").append(list.get(i + 1));
                body.add(line(row));
            }
            buttons.add(run(text("take").withColor(MINT), args + "-1 256"));
            if (index > 0) buttons.add(run(Component.translatable("vroomkit.garage.previous"), "rewards " + (index - 1)));
            if (index + 1 < pending.size()) {
                buttons.add(run(Component.translatable("vroomkit.garage.next"), "rewards " + (index + 1)));
            }
        }
        Pages.open(player, text("title").withColor(MINT), body, buttons);
        return 1;
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("vroomkit.rewards." + key, args);
    }
}
