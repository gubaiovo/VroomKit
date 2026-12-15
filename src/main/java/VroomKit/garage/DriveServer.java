package VroomKit.garage;

import VroomKit.challenge.CourseBook;
import VroomKit.control.DriveInput;
import VroomKit.control.DriveStatus;
import VroomKit.workshop.Materials;
import VroomKit.workshop.Workbench;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import static VroomKit.garage.CarKit.message;

/** One private world's host. Every entry point runs on the owning server thread. */
public final class DriveServer {
    private static final Map<MinecraftServer, DriveSession> SESSIONS = new IdentityHashMap<>();

    private DriveServer() {}

    public static void register(IEventBus modBus) {
        CarKit.ITEMS.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("6")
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
                        var session = current(player);
                        if (session != null) session.input(packet);
                    }
                }).playToClient(DriveStatus.TYPE, DriveStatus.CODEC));
        var events = NeoForge.EVENT_BUS;
        events.addListener((ServerTickEvent.Post event) -> {
            var server = event.getServer();
            if (server.isPaused() || !server.tickRateManager().runsNormally()) return;
            GuideBook.tick(server);
            var session = SESSIONS.get(server);
            if (session != null) session.tick();
        });
        events.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> close(event.getEntity(), false));
        events.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> close(event.getEntity(), true));
        events.addListener((ServerStoppedEvent event) -> {
            SESSIONS.remove(event.getServer());
            GuideBook.stop(event.getServer());
        });
    }

    static boolean allowed(ServerPlayer player) {
        var server = player.level().getServer();
        var host = server.getSingleplayerProfile();
        return host != null && !server.isPublished() && host.id().equals(player.getUUID())
                && player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isSleeping();
    }

    static boolean busy(ServerPlayer player) {
        return current(player) != null || GuideBook.active(player);
    }

    static void workshop(ServerPlayer player, Garage garage, Vehicle.Id id) {
        if (garage.shelved(id)) {
            player.sendSystemMessage(SceneActions.text("shelved", id.shortCode()));
            return;
        }
        if (!allowed(player) || busy(player)) {
            player.sendOverlayMessage(message("deployed"));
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
        if (GuideBook.active(player)) {
            player.sendOverlayMessage(message("deployed"));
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
            var state = surface.placement(player, pos, direction, null);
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
        GuideBook.close(player, notify);
        var session = current(player);
        if (session != null) session.end(notify);
    }
}
