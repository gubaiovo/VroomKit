package VroomKit.garage;

import VroomKit.challenge.SeriesCars;
import VroomKit.challenge.CourseCar;
import VroomKit.workshop.CarCard;
import VroomKit.workshop.CarCard.State;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** An inscription edits one immutable vehicle snapshot. It never accepts an owner, chassis or car ID. */
final class CollectionPage {
    private record Edit(UUID token, ServerPlayer player, ServerLevel level, int expires, Vehicle car, boolean creative) {}
    private static final Map<MinecraftServer, Edit> EDITS = new IdentityHashMap<>();

    private CollectionPage() {}

    static void stop(MinecraftServer server) { EDITS.remove(server); }

    static boolean creative(ServerPlayer player) {
        return player.isCreative() && Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)
                .test(player.createCommandSourceStack());
    }

    static void open(GarageDialogs menus, Vehicle requested, int requestedPage) {
        var player = menus.player();
        var server = player.level().getServer();
        stop(server);
        var garage = menus.garage();
        var cars = garage.ownedBy(player.getUUID());
        Vehicle focus = requested;
        if (focus == null && requestedPage == 0) {
            var held = CarKit.read(player.getMainHandItem());
            if (held != null) focus = cars.stream().filter(car -> car.id().equals(held.id())
                    && held.version() == car.holderVersion()).findFirst().orElse(null);
            if (focus == null) focus = garage.selected(player.getUUID()).orElse(null);
        }
        int last = Math.max(0, cars.size() - 1) / CarCard.PAGE;
        int page = focus == null ? Math.clamp(requestedPage - 1, 0, last) : cars.indexOf(focus) / CarCard.PAGE;
        int start = page * CarCard.PAGE;
        var visible = cars.subList(start, Math.min(cars.size(), start + CarCard.PAGE));
        var rows = visible.stream().map(v -> new CarCard.Row(v.id().value(), v.name())).toList();
        var token = UUID.randomUUID();
        if (focus == null && !visible.isEmpty()) focus = visible.getFirst();
        CarCard.Info info = null;
        if (focus != null) {
            info = info(player, garage, focus);
            if (!garage.shelved(focus.id()) && focus.state() == Vehicle.State.BOXED) {
                EDITS.put(server, new Edit(token, player, player.level(), server.getTickCount() + 12000,
                        focus, menus.editable()));
            }
        }
        PacketDistributor.sendToPlayer(player, new CarCard(token, page + 1, cars.size(), rows,
                focus == null ? 0 : visible.indexOf(focus), info, menus.editable(), !garage.blueprints().isEmpty(),
                LocalRules.mode(player)));
    }

    static CarCard.Info info(ServerPlayer player, Garage garage, Vehicle car) {
        var key = new Garage.Key(car.id(), car.holderVersion());
        boolean held = key.equals(CarKit.read(player.getMainHandItem()));
        boolean present = held || CarKit.carries(player, key);
        var state = car.state() == Vehicle.State.DEPLOYED ? State.DRIVING
                : car.holderVersion() == 1 ? State.UNPAIRED
                : garage.shelved(car.id()) ? (present ? State.DISPLAYED : State.MISSING_DISPLAYED)
                : present ? State.BOXED : State.MISSING;
        String reference = "";
        var factory = switch (car.origin()) {
            case STARTER, LONG_STARTER, SHORT_FRAME, LONG_FRAME -> GarageDialogs.appearance(car.origin().starter());
            case SPROUT, BEE, POSTCAT -> CourseCar.valueOf(car.origin().name()).model;
            case COMET -> SeriesCars.COMET;
            case PAPER_MOON -> SeriesCars.PAPER_MOON;
            case DESIGN -> {
                var id = car.source().orElseThrow();
                reference = id.shortCode() + " r" + id.revision();
                yield GarageDialogs.appearance(garage.blueprint(id).spec());
            }
            case REBUILT -> {
                try {
                    var projects = new ProjectStore(player).state();
                    var receipt = projects.builds().stream().filter(b -> car.id().equals(b.car())).findFirst();
                    if (receipt.isEmpty()) yield null;
                    var build = receipt.get();
                    reference = build.key().code() + " r" + build.key().revision();
                    yield GarageDialogs.appearance(build.replica(projects.shelf()).spec());
                } catch (WorldFile.Fault fault) {
                    CourseJournal.report(player, fault);
                    yield null;
                }
            }
        };
        var current = GarageDialogs.appearance(car.spec());
        boolean modified = factory != null && (!current.tuning().equals(factory.tuning())
                || !current.paint().equals(factory.paint()) || !current.body().sameLayout(factory.body()));
        return new CarCard.Info(state, car.series(), reference, modified, held,
                car.plate().author(), car.plate().note(), current.paint(), car.spec().build());
    }

    static void save(ServerPlayer player, CarCard.Inscription request) {
        var server = player.level().getServer();
        var edit = EDITS.get(server);
        if (edit == null || edit.player != player || !edit.token.equals(request.token())) return;
        stop(server);
        if (!Pages.ready(player)) return;
        try {
            var garage = GarageData.open(server);
            var car = edit.car;
            if (edit.level != player.level() || edit.expires < server.getTickCount()
                    || garage.owned(player.getUUID(), car.id()) != car || garage.shelved(car.id())) {
                player.sendOverlayMessage(CarKit.message("stale"));
                return;
            }
            boolean creative = edit.creative && creative(player);
            var paint = Vehicle.Paint.valueOf(request.paint().toUpperCase(Locale.ROOT));
            if (car.spec().paint() != paint && !creative) throw new IllegalArgumentException();
            var plate = new Vehicle.Plate(request.author().strip(), request.note().strip());
            var next = garage.inscribe(player.getUUID(), car.id(), request.name().strip(), plate, paint);
            new GarageDialogs(player, garage, creative).vehicle(next);
        } catch (GarageData.Unavailable | IllegalArgumentException invalid) {
            player.sendOverlayMessage(CarKit.message("stale"));
        }
    }
}
