package VroomKit.room;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Locale;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;

import static VroomKit.room.RoomSite.error;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static net.minecraft.network.chat.Component.translatable;

public final class RoomCommands {
    private RoomCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> create() {
        return literal("room")
                .then(literal("build")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(argument("origin", BlockPosArgument.blockPos()).executes(RoomCommands::build)))
                .then(literal("check")
                        .then(argument("origin", BlockPosArgument.blockPos()).executes(RoomCommands::check)))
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
        String coordinates = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        source.sendSuccess(() -> translatable("vroomkit.room.built", coordinates), false);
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
        context.getSource().sendSuccess(() -> translatable("vroomkit.room.checked", results.size()), false);
        return results.size();
    }

    private static int sample(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        double height = ScaleSample.show(site(context, true));
        context.getSource().sendSuccess(() -> translatable("vroomkit.room.sample", number(height)), false);
        return 1;
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }
}
