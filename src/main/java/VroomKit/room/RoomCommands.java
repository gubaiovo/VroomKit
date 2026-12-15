package VroomKit.room;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.PlainMessage;

import static VroomKit.room.RoomSite.error;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static net.minecraft.commands.arguments.StringArgument.getString;
import static net.minecraft.commands.arguments.StringArgument.greedyString;
import static net.minecraft.network.chat.Component.translatable;

public final class RoomCommands {
    private RoomCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> create() {
        return literal("room")
                .then(literal("build")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(argument("origin", BlockPosArgument.blockPos()).executes(RoomCommands::build)))
                .then(literal("showcase")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(argument("origin", BlockPosArgument.blockPos()).executes(RoomCommands::showcase)))
                .then(literal("check")
                        .then(argument("origin", BlockPosArgument.blockPos()).executes(RoomCommands::check)))
                .then(literal("routes")
                        .then(argument("origin", BlockPosArgument.blockPos()).executes(RoomCommands::routes)))
                .then(runCommand())
                .then(literal("stop").executes(ctx -> {
                    int count = TrialCar.stop(ctx.getSource().getPlayerOrException());
                    ctx.getSource().sendSuccess(() -> translatable(count > 0
                            ? "vroomkit.trial.stopped" : "vroomkit.trial.idle"), false);
                    return count;
                }))
                .then(literal("sample")
                        .then(argument("origin", BlockPosArgument.blockPos()).executes(RoomCommands::sample)));
    }

    private static RoomSite site(CommandContext<CommandSourceStack> context, boolean sample) throws CommandSyntaxException {
        var source = context.getSource();
        if (!source.getServer().isSingleplayer() || source.getServer().isPublished()) throw error("local");
        var site = new RoomSite(source.getLevel(), BlockPosArgument.getBlockPos(context, "origin"));
        site.requireLoaded(source.getPlayerOrException(), sample);
        return site;
    }

    private static int build(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        if (!player.isCreative()) throw error("creative");
        var site = site(context, false);
        site.build(player);
        var pos = site.origin();
        source.sendSuccess(() -> translatable("vroomkit.room.built", coordinates(pos))
                .withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand(
                        "/vroomkit room check " + coordinates(pos)))), false);
        return 1;
    }

    private static int showcase(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var player = context.getSource().getPlayerOrException();
        if (!player.isCreative()) throw error("creative");
        var site = site(context, false);
        site.build(player, Showcase::state);
        context.getSource().sendSuccess(() -> translatable("vroomkit.room.showcase",
                coordinates(site.origin().offset(3, 0, 4))), false);
        return 1;
    }

    private static int check(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var site = site(context, false);
        site.checkLayout();
        var results = new RoomProbes(site.level(), site.origin()).measure();
        for (var probe : results) {
            if (!probe.passed()) {
                throw error("probe", translatable("vroomkit.probe." + probe.name()),
                        number(probe.expected()), number(probe.measured()));
            }
        }
        context.getSource().sendSuccess(() -> translatable("vroomkit.room.checked", results.size())
                .append("\n").append(translatable("vroomkit.trial.choose").withColor(0x7DE8CA)
                        .withStyle(style -> style.withUnderlined(true).withClickEvent(
                                new ClickEvent.RunCommand("/vroomkit room routes " + coordinates(site.origin()))))), false);
        return results.size();
    }

    private static int sample(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        double height = ScaleSample.show(site(context, true));
        context.getSource().sendSuccess(() -> translatable("vroomkit.room.sample", number(height)), false);
        return 1;
    }

    static LiteralArgumentBuilder<CommandSourceStack> runCommand() {
        var origin = argument("origin", BlockPosArgument.blockPos()).executes(ctx -> run(ctx, DriveCourse.GARDEN));
        for (var course : DriveCourse.PRESETS) {
            origin.then(literal(course.id()).executes(ctx -> run(ctx, course)));
        }
        origin.then(literal("custom").then(argument("sequence", greedyString()).executes(ctx -> {
            DriveCourse course;
            try {
                course = DriveCourse.custom(getString(ctx, "sequence"));
            } catch (IllegalArgumentException invalid) {
                throw error("bad_input");
            }
            return run(ctx, course);
        })));
        return literal("run").then(origin);
    }

    private static int run(CommandContext<CommandSourceStack> ctx, DriveCourse course) throws CommandSyntaxException {
        var site = site(ctx, false);
        TrialCar.start(site, ctx.getSource().getPlayerOrException(), course);
        return 1;
    }

    private static int routes(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        var site = site(ctx, false);
        site.checkLayout();
        String prefix = "/vroomkit room run " + coordinates(site.origin()) + " ";
        var buttons = new ArrayList<ActionButton>();
        for (var course : DriveCourse.PRESETS) buttons.add(button(course.id(), prefix + course.id()));
        buttons.add(button("stop", "/vroomkit room stop"));
        var page = new CommonDialogData(translatable("vroomkit.trial.choose").withColor(0x7DE8CA),
                Optional.empty(), true, false, DialogAction.CLOSE,
                List.of(new PlainMessage(translatable("vroomkit.trial.help"), 255)), List.of());
        var done = new ActionButton(new CommonButtonData(translatable("vroomkit.guide.close"), 150), Optional.empty());
        ctx.getSource().getPlayerOrException().openDialog(Holder.direct(
                new MultiActionDialog(page, buttons, Optional.of(done), 2)));
        return 1;
    }

    private static ActionButton button(String label, String command) {
        return new ActionButton(new CommonButtonData(translatable("vroomkit.trial." + label), 120),
                Optional.of(new StaticAction(new ClickEvent.RunCommand(command))));
    }

    private static String coordinates(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }
}
