package VroomKit.garage;

import VroomKit.Handbook;
import VroomKit.challenge.BuildOffer;
import VroomKit.challenge.CourseBook;
import VroomKit.challenge.RewardReport;
import VroomKit.challenge.SeriesResult;
import VroomKit.challenge.Studio;
import VroomKit.challenge.SiteEdit;
import VroomKit.challenge.ToyLayout;
import VroomKit.challenge.TrialStatus;
import VroomKit.control.DriveInput;
import VroomKit.control.DriveStatus;
import VroomKit.ride.RideCatalog;
import VroomKit.ride.RideStatus;
import VroomKit.workshop.CarCard;
import VroomKit.workshop.Materials;
import VroomKit.workshop.Workbench;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import static VroomKit.garage.CarKit.message;

/** One private world's host. Every entry point runs on the owning server thread. */
public final class DriveServer {
    private static final Map<MinecraftServer, DriveSession> SESSIONS = new IdentityHashMap<>();

    private DriveServer() {}

    public static void register(IEventBus modBus) {
        RideKit.register(CarKit.ITEMS);
        CarKit.ITEMS.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("28")
                .playToClient(RideStatus.TYPE, RideStatus.CODEC)
                .playToClient(RideCatalog.TYPE, RideCatalog.CODEC)
                .playToServer(RideCatalog.Request.TYPE, RideCatalog.Request.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) RideWorkshop.handle(player, packet);
                })
                .playToClient(Handbook.TYPE, Handbook.CODEC)
                .playToClient(RewardReport.TYPE, RewardReport.CODEC)
                .playToClient(CarCard.TYPE, CarCard.CODEC)
                .playToServer(CarCard.Inscription.TYPE, CarCard.Inscription.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) CollectionPage.save(player, packet);
                })
                .playToClient(Studio.TYPE, Studio.CODEC)
                .playToServer(Studio.Request.TYPE, Studio.Request.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) StudioPage.handle(player, packet);
                })
                .playToClient(SiteEdit.TYPE, SiteEdit.CODEC)
                .playToServer(SiteEdit.Request.TYPE, SiteEdit.Request.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) SiteEditor.handle(player, packet);
                })
                .playToClient(BuildOffer.Aiming.TYPE, BuildOffer.Aiming.CODEC)
                .playToClient(BuildOffer.Closed.TYPE, BuildOffer.Closed.CODEC)
                .playToClient(BuildOffer.TYPE, BuildOffer.CODEC)
                .playToServer(BuildOffer.Reply.TYPE, BuildOffer.Reply.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) Placement.handle(player, packet);
                })
                .playToClient(ToyLayout.Update.TYPE, ToyLayout.Update.CODEC)
                .playToClient(SeriesResult.TYPE, SeriesResult.CODEC)
                .playToClient(TrialStatus.TYPE, TrialStatus.CODEC)
                .playToClient(CourseBook.Survey.TYPE, CourseBook.Survey.CODEC)
                .playToClient(CourseBook.Site.TYPE, CourseBook.Site.CODEC)
                .playToServer(CourseBook.Choice.TYPE, CourseBook.Choice.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) GuideBook.choose(player, packet);
                })
                .playToClient(Workbench.View.TYPE, Workbench.View.CODEC)
                .playToClient(Workbench.Receipt.TYPE, Workbench.Receipt.CODEC)
                .playToServer(Workbench.Apply.TYPE, Workbench.Apply.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) save(player, packet);
                })
                .playToServer(DriveInput.TYPE, DriveInput.CODEC, (packet, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        var ride = RideServer.active(player);
                        if (ride != null) {
                            ride.input(packet);
                            return;
                        }
                        var session = current(player);
                        if (session != null) session.input(packet);
                    }
                }).playToClient(DriveStatus.TYPE, DriveStatus.CODEC));
        var events = NeoForge.EVENT_BUS;
        events.addListener(Placement::interact);
        events.addListener((PlayerTickEvent.Pre event) -> {
            if (event.getEntity() instanceof ServerPlayer player) RideServer.checkSeat(player);
        });
        events.addListener((ServerTickEvent.Post event) -> {
            var server = event.getServer();
            if (server.isPaused() || !server.tickRateManager().runsNormally()) return;
            var session = SESSIONS.get(server);
            RideServer.tick(server);
            SiteEditor.tick(server);
            Placement.tick(server);
            ToySites.tick(server, session);
            if (session != null) session.tick();
        });
        events.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            SeatReturn.login(event.getEntity());
            CourseJournal.login(event.getEntity());
        });
        events.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            close(event.getEntity(), false);
            ToySites.stop(event.getEntity().level().getServer());
        });
        events.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            close(event.getEntity(), true);
            ToySites.load(event.getEntity());
        });
        events.addListener((PlayerEvent.PlayerRespawnEvent event) -> ToySites.load(event.getEntity()));
        events.addListener((ServerStoppedEvent event) -> {
            RideServer.stop(event.getServer());
            SESSIONS.remove(event.getServer());
            GuideBook.stop(event.getServer());
            SeriesPage.stop(event.getServer());
            CollectionPage.stop(event.getServer());
            StudioPage.stop(event.getServer());
            SiteEditor.stop(event.getServer(), SiteEdit.Note.CLOSED);
            Placement.stop(event.getServer());
            ToySites.stop(event.getServer());
        });
    }

    static boolean allowed(ServerPlayer player) {
        var server = player.level().getServer();
        var host = server.getSingleplayerProfile();
        return host != null && !server.isPublished() && host.id().equals(player.getUUID())
                && player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isSleeping();
    }

    static boolean busy(ServerPlayer player) {
        return current(player) != null || RideServer.active(player) != null;
    }

    static boolean loaned(ServerPlayer player) {
        var current = current(player);
        return current != null && current.permit instanceof CourseLoan;
    }

    static Component busyMessage(ServerPlayer player) {
        return loaned(player) ? CourseLoan.text("leave_first") : message("deployed");
    }

    static void withdraw(ServerPlayer player) {
        var session = current(player);
        if (session != null && session.permit instanceof CourseLoan) session.end(true);
    }

    static void borrow(ServerPlayer player, CourseSite site) {
        if (busy(player) || !allowed(player)) return;
        var level = player.level();
        var state = site.launch();
        var surface = new DrivingSurface(level, site.road());
        if (!(player.getMainHandItem().getItem() instanceof GuideBook) || !surface.safe(player, state, null)) {
            player.sendOverlayMessage(CourseLoan.text("closed"));
            return;
        }
        var display = new CarDisplay(level, site.car(), state);
        CourseLoan loan;
        try {
            loan = new CourseLoan(player, site);
            if (!level.addFreshEntity(display)) {
                loan.clearSite(player, CourseBook.End.BLOCKED);
                player.sendOverlayMessage(message("unavailable", site.origin().toShortString()));
                return;
            }
            loan.journal.activate();
        } catch (WorldFile.Fault fault) {
            if (!display.isRemoved()) display.discard();
            CourseJournal.report(player, fault);
            return;
        }
        var session = new DriveSession(player, loan, surface, site.heading(), state, display);
        SESSIONS.put(level.getServer(), session);
        loan.show(player);
        session.sync();
    }

    static void workshop(ServerPlayer player, Garage garage, Vehicle.Id id) {
        if (garage.shelved(id)) {
            player.sendSystemMessage(SceneActions.text("shelved", id.shortCode()));
            return;
        }
        if (!allowed(player) || busy(player)) {
            player.sendOverlayMessage(busyMessage(player));
            return;
        }
        PacketDistributor.sendToPlayer(player, garage.begin(player.getUUID(), id));
    }

    private static void save(ServerPlayer player, Workbench.Apply request) {
        var result = Workbench.Result.STALE;
        if (allowed(player) && !busy(player) && player.containerMenu == player.inventoryMenu) {
            try {
                var garage = GarageData.open(player.level().getServer());
                result = garage.assemble(player.getUUID(), request, bill -> player.isCreative()
                        ? Workbench.Result.OK : Materials.exchange(player.getInventory(), bill, true));
                if (result == Workbench.Result.OK) player.inventoryMenu.broadcastChanges();
            } catch (GarageData.Unavailable unavailable) {
                player.sendSystemMessage(message("stale"));
            }
        }
        PacketDistributor.sendToPlayer(player, new Workbench.Receipt(request.token(), result));
    }

    static void use(ServerPlayer player, BlockPos pos, boolean onTop) {
        if (!allowed(player)) {
            player.sendOverlayMessage(message("local"));
            return;
        }
        if (loaned(player)) {
            player.sendOverlayMessage(busyMessage(player));
            return;
        }
        var key = CarKit.read(player.getMainHandItem());
        if (key == null) {
            player.sendOverlayMessage(message("stale"));
            return;
        }
        var current = current(player);
        if (current != null && current.deployed()) {
            if (current.permit instanceof DrivePermit.Owned box && box.key.equals(key)) current.connect();
            else player.sendOverlayMessage(message("deployed"));
            return;
        }
        if (current != null) current.end(true);
        if (player.isShiftKeyDown()) {
            try {
                var garage = GarageData.open(player.level().getServer());
                var car = garage.resolveKey(player.getUUID(), key);
                if (pos == null && !garage.shelved(car.id())) workshop(player, garage, car.id());
                else garage.scenes.open(player, garage, car.id(), onTop ? pos : null);
            } catch (GarageData.Unavailable | IllegalArgumentException invalid) {
                player.sendOverlayMessage(message("stale"));
            }
            return;
        }
        if (!onTop || pos == null) {
            player.sendOverlayMessage(message("aim"));
            return;
        }
        try {
            var server = player.level().getServer();
            var garage = GarageData.open(server);
            var car = garage.resolveKey(player.getUUID(), key);
            if (garage.shelved(car.id())) {
                garage.scenes.open(player, garage, car.id(), null);
                return;
            }
            var surface = new DrivingSurface(player.level());
            var direction = player.getDirection();
            var state = surface.placement(player, pos, direction, null, car.spec().tuning());
            if (state == null) return;
            var display = new CarDisplay(player.level(), car, state);
            if (!player.level().addFreshEntity(display)) {
                player.sendOverlayMessage(message("unavailable", pos.toShortString()));
                return;
            }
            var permit = new DrivePermit.Owned(garage, key, pos.immutable(), direction);
            var session = new DriveSession(player, permit, surface, direction, state, display);
            SESSIONS.put(server, session);
            session.sync();
        } catch (GarageData.Unavailable | IllegalArgumentException invalid) {
            player.sendOverlayMessage(message("stale"));
        }
    }

    static void recall(ServerPlayer owner, Vehicle.Id id) {
        var session = current(owner);
        if (session != null && session.permit instanceof CourseLoan) {
            owner.sendSystemMessage(CourseLoan.text("leave_first"));
            return;
        }
        if (session == null || !(session.permit instanceof DrivePermit.Owned box)
                || !box.key.id().equals(id) || !session.deployed()) {
            owner.sendSystemMessage(message("stale"));
            return;
        }
        session.end(true);
    }

    static void remove(MinecraftServer server, DriveSession session) {
        SESSIONS.remove(server, session);
    }

    static boolean parkedOn(ServerLevel level, BlockPos pos, Vehicle.Id car) {
        var session = SESSIONS.get(level.getServer());
        return session != null && session.owner.level() == level && session.parkedOn(pos, car);
    }

    private static DriveSession current(ServerPlayer player) {
        var session = SESSIONS.get(player.level().getServer());
        return session != null && session.owner == player ? session : null;
    }

    private static void close(ServerPlayer player, boolean notify) {
        var ride = RideServer.active(player);
        if (ride != null) ride.close(notify, "packed");
        SiteEditor.stop(player.level().getServer(), SiteEdit.Note.CLOSED);
        GuideBook.close(player);
        SeriesPage.stop(player.level().getServer());
        CollectionPage.stop(player.level().getServer());
        StudioPage.stop(player.level().getServer());
        Placement.stop(player.level().getServer());
        var session = current(player);
        if (session != null) session.end(notify);
    }
}
