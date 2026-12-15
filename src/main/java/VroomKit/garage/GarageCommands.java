package VroomKit.garage;

import VroomKit.control.DrivingRange;
import VroomKit.room.ScaleSample;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.UUID;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static net.minecraft.commands.arguments.IntegerArgument.getInteger;
import static net.minecraft.commands.arguments.IntegerArgument.integer;
import static net.minecraft.commands.arguments.StringArgument.getString;
import static net.minecraft.commands.arguments.StringArgument.greedyString;
import static net.minecraft.commands.arguments.StringArgument.word;

/** Commands and dialog buttons share the same server-side ownership and permission checks. */
public final class GarageCommands {
    private GarageCommands() {}

    private record Access(Garage garage, UUID owner, GarageDialogs dialogs) {}

    @FunctionalInterface
    private interface Action {
        void run(Access access, CommandContext<CommandSourceStack> context) throws CommandSyntaxException;
    }

    public static LiteralArgumentBuilder<CommandSourceStack> create() {
        var edit = argument("car", word());
        for (var paint : Vehicle.Paint.values()) {
            edit.then(literal(GarageDialogs.colorId(paint))
                    .then(argument("name", greedyString()).executes(action(true, (a, ctx) -> {
                        String name = getString(ctx, "name").strip();
                        try {
                            Vehicle.checkName(name);
                        } catch (IllegalArgumentException invalid) {
                            throw error("name");
                        }
                        var car = a.garage.edit(a.owner, carId(ctx), name, paint);
                        a.garage.select(a.owner, car.id());
                        a.dialogs.vehicle(car);
                    }))));
        }
        var ranges = literal("range");
        for (int blocks : new int[]{16, 24, 32}) {
            ranges.then(literal(Integer.toString(blocks)).executes(action(false, (a, ctx) -> {
                var player = ctx.getSource().getPlayerOrException();
                if (a.garage.ownedBy(a.owner).stream().anyMatch(car -> car.state() == Vehicle.State.DEPLOYED)) {
                    player.sendSystemMessage(CarKit.message("deployed"));
                    return;
                }
                a.garage.setRange(new DrivingRange(blocks));
                player.sendSystemMessage(CarKit.message("range", blocks));
            })));
        }
        var scene = literal("scene")
                .executes(action(false, (a, ctx) -> a.garage.scenes.open(a.dialogs.player(), a.garage, null, null)))
                .then(literal("for").then(argument("car", word()).executes(action(false, (a, ctx) ->
                        a.garage.scenes.fromGarage(a.dialogs.player(), a.garage, carId(ctx), false)))))
                .then(literal("take").then(argument("car", word()).executes(action(false, (a, ctx) ->
                        a.garage.scenes.fromGarage(a.dialogs.player(), a.garage, carId(ctx), true)))))
                .then(literal("at").then(argument("support", BlockPosArgument.blockPos()).executes(action(false,
                        (a, ctx) -> a.garage.scenes.open(a.dialogs.player(), a.garage, null,
                                BlockPosArgument.getBlockPos(ctx, "support"))))))
                .then(literal("act").then(argument("ticket", word()).then(argument("choice", word())
                        .executes(action(false, (a, ctx) -> a.garage.scenes.choose(a.dialogs.player(), a.garage,
                                getString(ctx, "ticket"), getString(ctx, "choice")))))));
        var plate = argument("car", word());
        for (String field : new String[]{"name", "author", "note"}) {
            plate.then(literal(field).executes(action(false, (a, ctx) -> mark(a, ctx, field, "")))
                    .then(argument("value", greedyString()).executes(action(false, (a, ctx) ->
                            mark(a, ctx, field, getString(ctx, "value").strip())))));
        }
        return literal("garage")
                .then(scene)
                .then(literal("mark").then(plate))
                .then(ranges)
                .executes(action(false, (a, ctx) -> a.dialogs.cars(0)))
                .then(literal("page").then(argument("page", integer(1))
                        .executes(action(false, (a, ctx) -> a.dialogs.cars(getInteger(ctx, "page"))))))
                .then(literal("new").executes(action(true, (a, ctx) ->
                        a.dialogs.vehicle(a.garage.create(a.owner, "S-01")))))
                .then(literal("select").then(argument("car", word()).executes(action(false, (a, ctx) -> {
                    var id = carId(ctx);
                    a.garage.select(a.owner, id);
                    a.dialogs.vehicle(a.garage.owned(a.owner, id));
                }))))
                .then(literal("clear").executes(action(false, (a, ctx) -> {
                    a.garage.clearSelection(a.owner);
                    a.dialogs.cars(1);
                })))
                .then(literal("preview").then(argument("support", BlockPosArgument.blockPos())
                        .executes(action(false, (a, ctx) -> {
                            var car = a.garage.selected(a.owner).orElseThrow(() -> error("selection"));
                            var pos = BlockPosArgument.getBlockPos(ctx, "support");
                            if (a.garage.shelved(car.id())) throw error("shelved");
                            ScaleSample.preview(ctx.getSource().getPlayerOrException(), pos,
                                    GarageDialogs.model(car.spec()));
                            ctx.getSource().sendSuccess(() -> Component.translatable("vroomkit.garage.previewed",
                                    car.name(), car.id().shortCode()), false);
                        }))))
                .then(literal("shell").then(argument("car", word()).executes(action(false, (a, ctx) ->
                        StudioPage.open(a.dialogs.player(), a.garage.owned(a.owner, carId(ctx)))))))
                .then(literal("workshop").then(argument("car", word()).executes(action(false, (a, ctx) ->
                        DriveServer.workshop(ctx.getSource().getPlayerOrException(), a.garage, carId(ctx))))))
                .then(literal("kit").then(argument("car", word()).executes(action(false, (a, ctx) ->
                        CarKit.give(ctx.getSource().getPlayerOrException(), a.garage, carId(ctx))))))
                .then(literal("pack").then(argument("car", word()).executes(action(false, (a, ctx) ->
                        DriveServer.recall(ctx.getSource().getPlayerOrException(), carId(ctx))))))
                .then(literal("edit").then(edit))
                .then(literal("save").then(argument("car", word()).executes(action(true, (a, ctx) ->
                        a.dialogs.blueprint(a.garage.saveDesign(a.owner, carId(ctx)))))))
                .then(literal("blueprints").executes(action(false, (a, ctx) -> a.dialogs.designs(1)))
                        .then(argument("page", integer(1)).executes(action(false, (a, ctx) ->
                                a.dialogs.designs(getInteger(ctx, "page"))))))
                .then(work("view", false, (a, ctx) -> a.dialogs.blueprint(a.garage.blueprint(key(ctx)))))
                .then(work("rebuild", true, (a, ctx) -> a.dialogs.vehicle(a.garage.rebuild(a.owner, key(ctx)))));
    }

    private static void mark(Access access, CommandContext<CommandSourceStack> ctx, String field, String value)
            throws CommandSyntaxException {
        var car = access.garage.owned(access.owner, carId(ctx));
        if (access.garage.shelved(car.id())) throw error("shelved");
        if (!DriveServer.allowed(access.dialogs.player()) || car.state() != Vehicle.State.BOXED) throw error("reference");
        try {
            String name = field.equals("name") ? value : car.name();
            var plate = new Vehicle.Plate(field.equals("author") ? value : car.plate().author(),
                    field.equals("note") ? value : car.plate().note());
            access.dialogs.vehicle(access.garage.inscribe(access.owner, car.id(), name, plate));
        } catch (IllegalArgumentException invalid) {
            throw error("plate");
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> work(String verb, boolean write, Action handler) {
        return literal(verb).then(argument("work", word())
                .then(argument("revision", integer(1)).executes(action(write, handler))));
    }

    private static Vehicle.Id carId(CommandContext<CommandSourceStack> ctx) {
        return new Vehicle.Id(getString(ctx, "car"));
    }

    private static Blueprint.Key key(CommandContext<CommandSourceStack> ctx) {
        return new Blueprint.Key(getString(ctx, "work"), getInteger(ctx, "revision"));
    }

    private static Command<CommandSourceStack> action(boolean write, Action handler) {
        return ctx -> {
            var source = ctx.getSource();
            var player = source.getPlayerOrException();
            var server = source.getServer();
            var host = server.getSingleplayerProfile();
            if (host == null || server.isPublished() || !host.id().equals(player.getUUID())) throw error("local");
            boolean editable = player.isCreative()
                    && Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS).test(source);
            if (write && !editable) throw error("creative");
            try {
                var garage = GarageData.open(server);
                var view = new GarageDialogs(player, garage, editable);
                handler.run(new Access(garage, player.getUUID(), view), ctx);
                return 1;
            } catch (GarageData.Unavailable problem) {
                throw error(problem.reason == GarageData.Problem.UNSUPPORTED ? "unsupported" : "damaged");
            } catch (IllegalArgumentException invalid) {
                throw error("reference");
            }
        };
    }

    private static CommandSyntaxException error(String id) {
        return new SimpleCommandExceptionType(Component.translatable("vroomkit.garage.error." + id)).create();
    }
}
