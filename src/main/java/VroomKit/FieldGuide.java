package VroomKit;

import VroomKit.garage.GarageCommands;
import VroomKit.garage.RewardPage;
import VroomKit.garage.SeriesPage;
import VroomKit.garage.StudioPage;
import VroomKit.room.RoomCommands;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.neoforged.fml.ModList;

import static net.minecraft.commands.Commands.literal;
import static net.minecraft.network.chat.Component.translatable;

/** Keep developer room instructions available on demand, outside the player menu. */
record FieldGuide(String name, String version) {
    private static final int MINT = 0x7DE8CA;
    private static final int AMBER = 0xFFD184;

    void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal(VroomKitMod.MOD_ID)
                .executes(ctx -> open(ctx.getSource()))
                .then(literal("help").executes(ctx -> open(ctx.getSource()))
                        .then(literal("room").executes(ctx -> notes(ctx.getSource(), "room")))
                        .then(literal("showcase").executes(ctx -> notes(ctx.getSource(), "showcase")))
                        .then(literal("changes").executes(ctx -> notes(ctx.getSource(), "changes"))))
                .then(GarageCommands.create())
                .then(RewardPage.commands())
                .then(RewardPage.challenge())
                .then(SeriesPage.commands())
                .then(StudioPage.commands())
                .then(RoomCommands.create())
                .then(literal("version").executes(ctx -> {
                    ctx.getSource().sendSuccess(this::buildDetails, false);
                    return 1;
                })));
    }

    private int open(CommandSourceStack source) throws CommandSyntaxException {
        return RewardPage.handbook(source.getPlayerOrException(), version);
    }

    private int notes(CommandSourceStack source, String name) throws CommandSyntaxException {
        List<DialogBody> body = switch (name) {
            case "room" -> List.of(
                    new PlainMessage(translatable("vroomkit.guide.size").withColor(AMBER), 240),
                    message("vroomkit.guide.site"), message("vroomkit.guide.route"), message("vroomkit.guide.sample"));
            case "showcase" -> List.of(
                    new PlainMessage(translatable("vroomkit.guide.marks").withColor(AMBER), 240),
                    message("vroomkit.guide.first"), message("vroomkit.guide.second"),
                    message("vroomkit.guide.retry"), message("vroomkit.guide.board"));
            default -> List.of(new PlainMessage(buildDetails(), 240),
                    message("vroomkit.guide.notes"), message("vroomkit.guide.install"));
        };
        var page = page(translatable("vroomkit.guide." + name), body);
        source.getPlayerOrException().openDialog(Holder.direct(new NoticeDialog(page, done())));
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

    private static ActionButton done() {
        return new ActionButton(new CommonButtonData(translatable("vroomkit.guide.close"), 150), Optional.empty());
    }
}
