package VroomKit.garage;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.level.ServerPlayer;

/** Small, server-owned pages. Labels are never interpreted as commands. */
final class Pages {
    static final int GOLD = 0xFFD184, MINT = 0x7DE8CA;
    private Pages() {}

    static boolean ready(ServerPlayer player) {
        if (DriveServer.allowed(player) && !DriveServer.busy(player) && player.containerMenu == player.inventoryMenu
                && player.inventoryMenu.getCarried().isEmpty()) return true;
        player.sendOverlayMessage(CarKit.message(DriveServer.allowed(player) ? "deployed" : "local"));
        return false;
    }

    static ActionButton run(Component title, String args) {
        var click = new ClickEvent.RunCommand(args.isEmpty() ? "/vroomkit" : "/vroomkit " + args);
        return new ActionButton(new CommonButtonData(title, 120), Optional.of(new StaticAction(click)));
    }

    static PlainMessage line(Component text) { return new PlainMessage(text, 246); }

    static void open(ServerPlayer player, Component title, List<DialogBody> body, List<ActionButton> actions) {
        var data = new CommonDialogData(title, Optional.empty(), true, false, DialogAction.CLOSE, body, List.of());
        var done = new ActionButton(new CommonButtonData(Component.translatable("vroomkit.guide.close"), 144),
                Optional.empty());
        player.openDialog(Holder.direct(new MultiActionDialog(data, actions, Optional.of(done),
                actions.size() < 3 ? 1 : 2)));
    }
}
