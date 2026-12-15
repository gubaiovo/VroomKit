package VroomKit.garage;

import VroomKit.workshop.Appearance;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.Input;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.CommandTemplate;
import net.minecraft.server.dialog.action.ParsedTemplate;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.input.SingleOptionInput;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStackTemplate;

/** All buttons use full IDs. Short codes and custom labels are for display only. */
record GarageDialogs(ServerPlayer player, Garage garage, boolean editable) {
    private static final String ROOT = "/vroomkit garage";
    private static final int MINT = 0x7DE8CA;
    private static final int GOLD = 0xFFD184;
    private static final int PAGE_SIZE = 6;

    void cars(int page) {
        var cars = garage.ownedBy(player.getUUID());
        var selected = garage.selected(player.getUUID());
        var body = new ArrayList<DialogBody>();
        body.add(message(text("count", cars.size()).withColor(GOLD)));
        if (cars.isEmpty()) {
            body.add(message(text(editable ? "empty" : "empty_readonly")));
        } else if (selected.isPresent()) {
            var car = selected.get();
            body.add(item(car.spec(), text("selected", car.name(), car.id().shortCode())));
        } else {
            body.add(message(text("choose")));
        }

        var buttons = new ArrayList<ActionButton>();
        if (editable) buttons.add(run(text("new"), "new"));
        buttons.add(run(text("designs"), "blueprints"));
        int start = startIndex(cars.size(), page);
        for (var car : cars.subList(start, Math.min(cars.size(), start + PAGE_SIZE))) {
            buttons.add(run(label(car.name(), car.id().shortCode(), car.spec()), "select " + car.id().value()));
        }
        paginate(buttons, "page", cars.size(), start);
        if (selected.isPresent()) buttons.add(run(text("clear"), "clear"));
        open("title", body, buttons);
    }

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

    void vehicle(Vehicle car) {
        String id = car.id().value();
        var body = new ArrayList<DialogBody>();
        body.add(item(car.spec(), Component.literal(car.name()).withColor(GOLD)));
        boolean boxed = car.state() == Vehicle.State.BOXED;
        boolean shelf = garage.shelved(car.id());
        if (!car.plate().author().isEmpty()) body.add(message(text("by", car.plate().author())));
        if (!car.plate().note().isEmpty()) body.add(message(Component.literal(car.plate().note())));
        body.add(message(text(boxed ? "ownership" : "driving", car.holderVersion())));
        body.add(message(Component.literal(id).withColor(MINT)));
        car.source().ifPresent(key -> body.add(message(text("origin", key.shortCode(), key.revision()))));
        body.add(message(text(shelf ? "shelf_hint" : boxed ? "kit_hint" : "pack_hint")));
        var buttons = new ArrayList<ActionButton>();
        if (boxed) {
            if (!shelf) buttons.add(run(text("workshop"), "workshop " + id));
            buttons.add(run(text("shell"), "shell " + id));
            if (car.holderVersion() > 1) buttons.add(run(text("scene"), "scene for " + id));
            if (!shelf) buttons.add(click(text("plate"), new ClickEvent.ShowDialog(Holder.direct(plate(car)))));
            buttons.add(run(text(car.holderVersion() == 1 ? "pair" : "find"), "kit " + id));
        } else {
            buttons.add(run(text("pack"), "pack " + id));
        }
        if (editable && boxed && !shelf) {
            buttons.add(click(text("edit"), new ClickEvent.ShowDialog(Holder.direct(editor(car)))));
        }
        buttons.add(run(text("title"), ""));
        buttons.add(click(text("copy_id"), new ClickEvent.CopyToClipboard(id)));
        open("vehicle", body, buttons);
    }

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
            buttons.add(run(SceneActions.text("confirm"), prefix + "confirm"));
            buttons.add(new ActionButton(new CommonButtonData(text("cancel"), 120), Optional.empty()));
        } else {
            for (var kind : ScenePiece.Kind.values()) {
                String key = SceneActions.key(kind);
                boolean placed = parts.stream().anyMatch(p -> p.kind() == kind);
                if (ticket.target() != null) {
                    buttons.add(run(SceneActions.text((placed ? "move_" : "put_") + key), prefix + key));
                }
                if (placed) buttons.add(run(SceneActions.text("take_" + key), prefix + "take_" + key));
            }
            if (!parts.isEmpty()) buttons.add(run(SceneActions.text("fold"), prefix + "review"));
            if (!garage.shelved(car.id())) buttons.add(run(text("workshop"), "workshop " + car.id().value()));
            buttons.add(run(text("vehicle"), "select " + car.id().value()));
        }
        open(ticket.confirm() ? "collection" : "scene", body, buttons);
    }

    private MultiActionDialog plate(Vehicle car) {
        var buttons = new ArrayList<ActionButton>();
        buttons.add(field(car, "name", car.name(), 48));
        buttons.add(field(car, "author", car.plate().author(), 32));
        buttons.add(field(car, "note", car.plate().note(), 96));
        buttons.add(run(text("cancel"), "select " + car.id().value()));
        return new MultiActionDialog(page("plate", List.of(message(text("plate_hint"))), List.of()),
                buttons, Optional.empty(), 2);
    }

    private ActionButton field(Vehicle car, String field, String initial, int length) {
        var input = new Input("value", new TextInput(236, text(field), true, initial, length, Optional.empty()));
        String raw = ROOT + " mark " + car.id().value() + " " + field + " $(value)";
        var template = ParsedTemplate.CODEC.parse(NbtOps.INSTANCE, StringTag.valueOf(raw)).getOrThrow();
        var apply = new ActionButton(new CommonButtonData(text("apply"), 116), Optional.of(new CommandTemplate(template)));
        var cancel = run(text("cancel"), "select " + car.id().value());
        var editor = new MultiActionDialog(page("plate", List.of(message(text("plate_hint"))), List.of(input)),
                List.of(apply, cancel), Optional.empty(), 2);
        return click(text("field_" + field), new ClickEvent.ShowDialog(Holder.direct(editor)));
    }

    private MultiActionDialog editor(Vehicle car) {
        var colors = Arrays.stream(Vehicle.Paint.values()).map(paint ->
                new SingleOptionInput.Entry(colorId(paint), Optional.of(colorName(paint)), car.spec().paint() == paint))
                .toList();
        var inputs = List.of(
                new Input("name", new TextInput(214, text("name"), true, car.name(), 48, Optional.empty())),
                new Input("paint", new SingleOptionInput(214, colors, text("paint"), true)));
        // The only substituted free text is the final greedy argument. Names are never executed.
        String raw = ROOT + " edit " + car.id().value() + " $(paint) $(name)";
        var template = ParsedTemplate.CODEC.parse(NbtOps.INSTANCE, StringTag.valueOf(raw)).getOrThrow();
        var apply = new ActionButton(new CommonButtonData(text("apply"), 116), Optional.of(new CommandTemplate(template)));
        var cancel = run(text("cancel"), "select " + car.id().value());
        return new MultiActionDialog(page("edit", List.of(message(text("edit_hint"))), inputs),
                List.of(apply, cancel), Optional.empty(), 2);
    }

    private void open(String title, List<DialogBody> body, List<ActionButton> buttons) {
        var done = new ActionButton(new CommonButtonData(Component.translatable("vroomkit.guide.close"), 150),
                Optional.empty());
        player.openDialog(Holder.direct(new MultiActionDialog(page(title, body, List.of()),
                buttons, Optional.of(done), 2)));
    }

    private static CommonDialogData page(String title, List<DialogBody> body, List<Input> inputs) {
        return new CommonDialogData(text(title).withColor(MINT), Optional.empty(), true, false,
                DialogAction.CLOSE, body, inputs);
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
        return new Appearance(spec.body(), colorId(spec.paint()), spec.tires(), 32);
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
        };
        return Component.literal(shortened).withColor(color).append(Component.literal("  " + code).withColor(0xDDDDDD));
    }

    private static ItemBody item(Vehicle.Spec spec, Component name) {
        var wheels = Component.translatable("item.vroomkit." + spec.tires().item);
        var caption = Component.empty().append(name).append("\n").append(text("short", colorName(spec.paint()), wheels));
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
