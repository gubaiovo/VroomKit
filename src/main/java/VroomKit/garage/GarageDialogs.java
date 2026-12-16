package VroomKit.garage;

import VroomKit.workshop.Appearance;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStackTemplate;

/** All buttons use full IDs. Short codes and custom labels are for display only. */
record GarageDialogs(ServerPlayer player, Garage garage, boolean editable) {
    private static final String ROOT = "/vroomkit garage";
    private static final int MINT = 0x7DE8CA;
    private static final int GOLD = 0xFFD184;
    private static final int PAGE_SIZE = 6;

    void cars(int page) { CollectionPage.open(this, null, page); }

    void designs(int page) {
        var designs = garage.blueprints();
        var buttons = new ArrayList<ActionButton>();
        buttons.add(run(text("title"), ""));
        int start = startIndex(designs.size(), page);
        for (var design : designs.subList(start, Math.min(designs.size(), start + PAGE_SIZE))) {
            buttons.add(run(label(design.title(), design.key().shortCode(), design.spec()),
                    "view " + keyArguments(design.key())));
        }
        paginate(buttons, "blueprints", designs.size(), start);
        open("designs", List.of(message(text("design_count", designs.size()).withColor(GOLD)),
                message(text(designs.isEmpty() ? "no_designs" : "design_hint"))), buttons);
    }

    void vehicle(Vehicle car) { CollectionPage.open(this, car, 0); }

    void blueprint(Blueprint design) {
        var key = design.key();
        var buttons = new ArrayList<ActionButton>();
        if (editable) buttons.add(run(text("rebuild"), "rebuild " + keyArguments(key)));
        buttons.add(run(text("designs"), "blueprints"));
        buttons.add(run(text("title"), ""));
        open("blueprint", List.of(item(design.spec(), Component.literal(design.title()).withColor(GOLD)),
                message(text("revision", key.revision())),
                message(Component.literal(key.workId()).withColor(MINT)),
                message(text("snapshot"))), buttons);
    }

    void scene(SceneActions.Ticket ticket) {
        var car = ticket.car();
        var body = new ArrayList<DialogBody>();
        body.add(item(car.spec(), text("selected", car.name(), car.id().shortCode()).withColor(GOLD)));
        var buttons = new ArrayList<ActionButton>();
        String prefix = "scene act " + ticket.token() + " ";
        var parts = ticket.pieces();
        if (ticket.confirm()) {
            body.add(message(SceneActions.text("review").copy().withColor(GOLD)));
        } else if (ticket.target() != null) {
            body.add(message(SceneActions.text("target", ticket.target().toShortString(),
                    Component.translatable("vroomkit.drive." + ticket.facing().getName()))));
        } else {
            body.add(message(SceneActions.text("aim")));
        }
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            var status = ticket.states().get(i);
            var label = SceneActions.text(SceneActions.key(part.kind()));
            var where = part.pos().toShortString();
            var detail = status == SceneActions.Status.HERE ? Component.literal(where)
                    : SceneActions.text(SceneActions.key(status), where, part.dimension()).copy().withColor(0xFF9999);
            body.add(message(label.copy().withColor(MINT).append("  ").append(detail)));
        }
        if (ticket.confirm()) {
            if (parts.size() > 1) {
                for (int i = 0; i < parts.size(); i++) {
                    if (ticket.states().get(i) != SceneActions.Status.HERE) continue;
                    String take = "take_" + SceneActions.key(parts.get(i).kind());
                    buttons.add(run(SceneActions.text(take), prefix + take));
                }
            }
            buttons.add(run(SceneActions.text("confirm"), prefix + "confirm"));
        } else {
            boolean scenes = LocalRules.mode(player).scenes();
            for (var kind : ScenePiece.Kind.values()) {
                if (!scenes && kind != ScenePiece.Kind.CASE) continue;
                String key = SceneActions.key(kind);
                boolean placed = parts.stream().anyMatch(p -> p.kind() == kind);
                buttons.add(run(SceneActions.text((placed ? "move_" : "put_") + key), prefix + key));
            }
            if (parts.size() == 1 && ticket.states().getFirst() == SceneActions.Status.HERE) {
                String take = "take_" + SceneActions.key(parts.getFirst().kind());
                buttons.add(run(SceneActions.text(take), prefix + take));
            } else if (!parts.isEmpty()) {
                buttons.add(run(SceneActions.text("fold"), prefix + "review"));
            }
        }
        open(ticket.confirm() ? "collection" : "scene", body, buttons);
    }

    private void open(String title, List<DialogBody> body, List<ActionButton> buttons) {
        buttons.add(Pages.run(RewardPage.text("home"), ""));
        var done = new ActionButton(new CommonButtonData(Component.translatable("vroomkit.guide.close"), 150),
                Optional.empty());
        player.openDialog(Holder.direct(new MultiActionDialog(page(title, body),
                buttons, Optional.of(done), 2)));
    }

    private static CommonDialogData page(String title, List<DialogBody> body) {
        return new CommonDialogData(text(title).withColor(MINT), Optional.empty(), true, false,
                DialogAction.CLOSE, body, List.of());
    }

    private static int startIndex(int size, int page) {
        return Math.min(page - 1, Math.max(0, size - 1) / PAGE_SIZE) * PAGE_SIZE;
    }

    private static void paginate(List<ActionButton> buttons, String verb, int size, int start) {
        int page = start / PAGE_SIZE + 1;
        if (page > 1) buttons.add(run(text("previous"), verb + " " + (page - 1)));
        if (start + PAGE_SIZE < size) buttons.add(run(text("next"), verb + " " + (page + 1)));
    }

    private static String keyArguments(Blueprint.Key key) {
        return key.workId() + " " + key.revision();
    }

    static String colorId(Vehicle.Paint paint) {
        return paint.name().toLowerCase(Locale.ROOT);
    }

    private static Component colorName(Vehicle.Paint paint) {
        return text("color." + colorId(paint));
    }

    static ItemStackTemplate model(Vehicle.Spec spec) {
        return appearance(spec).model();
    }

    static Appearance appearance(Vehicle.Spec spec) {
        return new Appearance(spec.body(), colorId(spec.paint()), spec.tuning(), 32);
    }

    private static Component label(String name, String code, Vehicle.Spec spec) {
        var shortened = name.codePointCount(0, name.length()) > 6 ? name.substring(0, name.offsetByCodePoints(0, 5)) + "…" : name;
        int color = switch (spec.paint()) {
            case AMBER -> GOLD;
            case CYAN -> 0x75D9F8;
            case RED -> 0xFF9385;
            case MINT -> MINT;
            case COBALT -> 0x8BAFFF;
            case IVORY -> 0xFFF1CA;
            case HONEY -> 0xFFCA32;
            case TANGERINE -> 0xFB8436;
        };
        return Component.literal(shortened).withColor(color).append(Component.literal("  " + code).withColor(0xDDDDDD));
    }

    private static ItemBody item(Vehicle.Spec spec, Component name) {
        var caption = Component.empty().append(name).append(" · ").append(colorName(spec.paint())).append("\n")
                .append(Appearance.summary(spec.tuning()));
        return new ItemBody(model(spec), Optional.of(new PlainMessage(caption, 215)), false, false, 20, 16);
    }

    private static PlainMessage message(Component caption) {
        return new PlainMessage(caption, 250);
    }

    private static MutableComponent text(String id, Object... args) {
        return Component.translatable("vroomkit.garage." + id, args);
    }

    private static ActionButton run(Component label, String args) {
        return click(label, new ClickEvent.RunCommand(args.isEmpty() ? ROOT : ROOT + " " + args));
    }

    private static ActionButton click(Component label, ClickEvent event) {
        return new ActionButton(new CommonButtonData(label, 120), Optional.of(new StaticAction(event)));
    }
}
