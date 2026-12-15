package VroomKit;

import VroomKit.garage.GarageCommands;
import VroomKit.garage.RewardPage;
import VroomKit.garage.SeriesPage;
import VroomKit.garage.StudioPage;
import VroomKit.room.RoomCommands;
import VroomKit.room.ScaleSample;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.neoforged.fml.ModList;

import static net.minecraft.commands.Commands.literal;
import static net.minecraft.network.chat.Component.translatable;

/** Vanilla dialogs keep the guide available without loading any client classes here. */
record FieldGuide(String name, String version) {
    private static final int MINT = 0x7DE8CA;
    private static final int AMBER = 0xFFD184;

    void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal(VroomKitMod.MOD_ID)
                .executes(ctx -> open(ctx.getSource()))
                .then(literal("help").executes(ctx -> open(ctx.getSource())))
                .then(GarageCommands.create())
                .then(RewardPage.commands())
                .then(SeriesPage.commands())
                .then(StudioPage.commands())
                .then(RoomCommands.create())
                .then(literal("version").executes(ctx -> {
                    ctx.getSource().sendSuccess(this::buildDetails, false);
                    return 1;
                })));
    }

    private int open(CommandSourceStack source) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var home = page(title(), List.of(
                new PlainMessage(translatable("vroomkit.guide.stage").withColor(AMBER), 240),
                new ItemBody(ScaleSample.model(), Optional.of(new PlainMessage(
                        translatable("vroomkit.guide.intro"), 202)), false, false, 20, 16),
                message("vroomkit.guide.help")));
        var room = new NoticeDialog(page(translatable("vroomkit.guide.room"), List.of(
                new PlainMessage(translatable("vroomkit.guide.size").withColor(AMBER), 240),
                message("vroomkit.guide.site"),
                message("vroomkit.guide.route"),
                message("vroomkit.guide.sample"))), done());
        var recipes = new NoticeDialog(page(translatable("vroomkit.guide.recipes"), List.of(
                message("vroomkit.guide.craft"),
                message("vroomkit.guide.recipe.guide"),
                message("vroomkit.guide.recipe.launch"),
                message("vroomkit.guide.recipe.straight"),
                message("vroomkit.guide.recipe.corner"),
                message("vroomkit.guide.recipe.series_key"),
                message("vroomkit.guide.recipe.track_slope"),
                message("vroomkit.guide.recipe.bridge"),
                message("vroomkit.guide.recipe.span"),
                message("vroomkit.guide.recipe.starter_box"),
                message("vroomkit.guide.recipe.tire_tread"),
                message("vroomkit.guide.recipe.tire_road"),
                message("vroomkit.guide.recipe.brick"),
                message("vroomkit.guide.recipe.tile"),
                message("vroomkit.guide.recipe.slope"),
                message("vroomkit.guide.recipe.curve_shell"),
                message("vroomkit.guide.recipe.window"),
                message("vroomkit.guide.recipe.light"),
                message("vroomkit.guide.recipe.sticker"),
                message("vroomkit.guide.recipe.pocket_ramp"),
                message("vroomkit.guide.recipe.light_tray"))), done());
        var showcase = new NoticeDialog(page(translatable("vroomkit.guide.showcase"), List.of(
                new PlainMessage(translatable("vroomkit.guide.marks").withColor(AMBER), 240),
                message("vroomkit.guide.first"),
                message("vroomkit.guide.second"),
                message("vroomkit.guide.retry"),
                message("vroomkit.guide.board"))), done());
        var changes = new NoticeDialog(page(translatable("vroomkit.guide.changes"), List.of(
                new PlainMessage(buildDetails(), 240),
                message("vroomkit.guide.notes"),
                message("vroomkit.guide.install"))), done());
        player.openDialog(Holder.direct(new MultiActionDialog(home,
                List.of(command("vroomkit.garage.title", "/vroomkit garage"),
                        command("vroomkit.studio.title", "/vroomkit works"),
                        link("vroomkit.guide.recipes", recipes), link("vroomkit.guide.room", room),
                        link("vroomkit.guide.showcase", showcase), link("vroomkit.guide.changes", changes)),
                Optional.of(done()), 2)));
        return 1;
    }

    private Component title() {
        return Component.literal(name).withColor(MINT)
                .append(Component.literal("   " + version).withColor(0xFFFFFF));
    }

    private Component buildDetails() {
        var loader = ModList.get().getModContainerById("neoforge").orElseThrow().getModInfo();
        return Component.empty().append(title()).append("\nMinecraft " + SharedConstants.getCurrentVersion().name()
                + "  /  NeoForge " + loader.getVersion()).append("\n" + name + "-" + version + ".jar");
    }

    private static PlainMessage message(String key) {
        return new PlainMessage(translatable(key), 240);
    }

    private static CommonDialogData page(Component title, List<DialogBody> body) {
        return new CommonDialogData(title, Optional.empty(), true, false, DialogAction.CLOSE, body, List.of());
    }

    private static ActionButton link(String key, Dialog target) {
        var action = new StaticAction(new ClickEvent.ShowDialog(Holder.direct(target)));
        return new ActionButton(new CommonButtonData(translatable(key), 112), Optional.of(action));
    }

    private static ActionButton command(String key, String command) {
        var action = new StaticAction(new ClickEvent.RunCommand(command));
        return new ActionButton(new CommonButtonData(translatable(key), 112), Optional.of(action));
    }

    private static ActionButton done() {
        return new ActionButton(new CommonButtonData(translatable("vroomkit.guide.close"), 150), Optional.empty());
    }
}
