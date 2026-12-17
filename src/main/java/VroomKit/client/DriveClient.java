package VroomKit.client;

import VroomKit.Handbook;
import VroomKit.VroomKitMod;
import VroomKit.challenge.BuildOffer;
import VroomKit.challenge.SiteEdit;
import VroomKit.challenge.CourseBook;
import VroomKit.challenge.RewardReport;
import VroomKit.challenge.SeriesResult;
import VroomKit.challenge.Studio;
import VroomKit.challenge.ToyLayout;
import VroomKit.challenge.TrialStatus;
import VroomKit.control.DriveInput;
import VroomKit.control.DriveStatus;
import VroomKit.control.DriveStatus.Condition;
import VroomKit.control.DriveStatus.Mode;
import VroomKit.control.DrivingRange;
import VroomKit.ride.RideCatalog;
import VroomKit.ride.RideStatus;
import VroomKit.workshop.CarCard;
import VroomKit.workshop.Workbench;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ClientPauseChangeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.event.RegisterPictureInPictureRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHudLayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import static VroomKit.client.DriveKeys.*;
import static VroomKit.control.DriveInput.*;

@Mod(value = VroomKitMod.MOD_ID, dist = Dist.CLIENT)
public final class DriveClient {
    private static final ClientInput LOCKED = new ClientInput();
    private static LocalPlayer driver;
    private static ClientInput previous;
    private static DriveStatus status;
    private static UUID released;
    private static int sequence, age;
    private static boolean suspended, aiming;
    private static DriveCamera.View view = DriveCamera.View.EYES;

    public DriveClient(IEventBus bus) {
        bus.addListener(DriveKeys::register);
        bus.addListener(CarItemModel::register);
        bus.addListener(CaseRenderer::register);
        bus.addListener((RegisterPictureInPictureRenderersEvent event) ->
                event.register(TurntableRenderer.View.class, TurntableRenderer::new));
        bus.addListener((AddClientReloadListenersEvent event) -> event.addListener(
                Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "shells"),
                (ResourceManagerReloadListener) manager -> CarItemModel.clear()));
        bus.addListener((RegisterClientPayloadHandlersEvent event) -> {
            event.register(Handbook.TYPE, (packet, context) -> {
                var game = Minecraft.getInstance();
                if (game.player != null && driver == null) game.gui.setScreen(new GuideScreen(packet));
            });
            event.register(RewardReport.TYPE, (packet, context) -> {
                var game = Minecraft.getInstance();
                if (game.player != null && driver == null
                        && (packet.notice() != RewardReport.Notice.FINISH || game.gui.screen() == null)) {
                    game.gui.setScreen(new RewardScreen(packet));
                }
            });
            event.register(CourseBook.Survey.TYPE, (packet, context) -> {
                var game = Minecraft.getInstance();
                if (game.player == null || driver != null) return;
                if (packet.previous() == null) game.gui.setScreen(new ChallengeScreen(packet));
                else if (game.gui.screen() instanceof ChallengeScreen screen) screen.refresh(packet);
            });
            event.register(CarCard.TYPE, (packet, context) -> {
                var game = Minecraft.getInstance();
                if (game.player != null && driver == null) game.gui.setScreen(new GarageScreen(packet));
            });
            event.register(Studio.TYPE, (packet, context) -> {
                var game = Minecraft.getInstance();
                if (game.player != null && driver == null) {
                    SiteInput.ready();
                    game.gui.setScreen(new StudioScreen(packet, GarageScreen.returnToCar(game)));
                }
            });
            event.register(SiteEdit.TYPE, (packet, context) -> Building.receive(packet));
            event.register(BuildOffer.Aiming.TYPE, (packet, context) -> aiming = packet.active());
            event.register(BuildOffer.Closed.TYPE, (packet, context) -> SitePreview.closed(packet.token()));
            event.register(BuildOffer.TYPE, (packet, context) -> {
                var game = Minecraft.getInstance();
                if (game.player == null || driver != null) return;
                if (packet.live()) SitePreview.receive(packet);
                else if (packet.previous() == null) game.gui.setScreen(new PlacementScreen(packet));
                else if (game.gui.screen() instanceof PlacementScreen screen) screen.refresh(packet);
            });
            event.register(ToyLayout.Update.TYPE, (packet, context) -> ToyRenderer.update(packet));
            event.register(SeriesResult.TYPE, (packet, context) -> {
                var game = Minecraft.getInstance();
                if (game.player != null && driver == null) game.gui.setScreen(new RevealScreen(packet.prize()));
            });
            event.register(TrialStatus.TYPE, (packet, context) -> CourseRenderer.receive(packet));
            event.register(CourseBook.Site.TYPE, (packet, context) -> CourseRenderer.receive(packet));
            event.register(DriveStatus.TYPE, (packet, context) -> receive(packet));
            event.register(RideStatus.TYPE, (packet, context) -> receive(packet));
            event.register(RideCatalog.TYPE, (packet, context) -> {
                var screen = Minecraft.getInstance().gui.screen();
                if (screen instanceof RecipeScreen recipes) recipes.receive(packet);
                else if (screen instanceof RewardScreen rewards) rewards.receive(packet);
            });
            event.register(Workbench.View.TYPE, (packet, context) -> {
                var game = Minecraft.getInstance();
                if (game.player != null && driver == null) game.gui.setScreen(new WorkshopScreen(packet, GarageScreen.returnToCar(game)));
            });
            event.register(Workbench.Receipt.TYPE, (packet, context) -> {
                if (Minecraft.getInstance().gui.screen() instanceof WorkshopScreen screen) screen.receive(packet);
            });
        });
        bus.addListener((RegisterHudLayersEvent event) ->
                event.registerAboveAll(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "driver"), graphics -> {
                    if (RideClient.active()) RideClient.hud(graphics);
                    else if (SitePreview.active()) SitePreview.current().render(graphics);
                    else if (Building.active()) Building.render(graphics);
                    else if (status != null && (status.mode() != Mode.PARK || age < 100)) {
                        DriveHud.render(graphics, status, view);
                    }
                }));
        var events = NeoForge.EVENT_BUS;
        events.addListener((PlayerInteractEvent.RightClickBlock event) -> {
            if (event.getLevel().isClientSide() && (aiming || SiteInput.active()) && event.getHand() == InteractionHand.MAIN_HAND) {
                event.setCancellationResult(InteractionResult.SUCCESS);
                event.setCanceled(true);
            }
        });
        RideClient.register(events);
        events.addListener(ToyRenderer::extract);
        events.addListener(ToyRenderer::submit);
        events.addListener(CourseRenderer::extract);
        events.addListener(CourseRenderer::submit);
        events.addListener(SiteInput::key);
        events.addListener((ClientTickEvent.Pre event) -> tick(Minecraft.getInstance()));
        events.addListener((ClientTickEvent.Post event) -> SiteInput.apply(Minecraft.getInstance()));
        events.addListener((ScreenEvent.Opening event) -> suspend());
        events.addListener((ClientPauseChangeEvent.Post event) -> {
            if (event.isPaused()) suspend();
        });
        events.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> disconnect());
        events.addListener((ClientPlayerNetworkEvent.Clone event) -> disconnect());
        events.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel().isClientSide()) {
                reset();
                SiteInput.clear();
                CourseRenderer.clear();
                ToyRenderer.clear();
                CarItemModel.clear();
            }
        });
        events.addListener((RenderHandEvent event) -> {
            if (driver != null || SiteInput.active()) event.setCanceled(true);
        });
        events.addListener((ExtractBlockOutlineRenderStateEvent event) -> {
            if (driver != null || SiteInput.active()) event.setCanceled(true);
        });
        events.addListener((RenderHudLayerEvent.Pre event) -> {
            if (driver != null && VanillaHudLayers.CROSSHAIR.equals(event.getName())) event.setCanceled(true);
        });
        events.addListener((InputEvent.InteractionKeyMappingTriggered event) -> {
            if (driver != null || SiteInput.active()) {
                event.setSwingHand(false);
                event.setCanceled(true);
            }
        });
    }

    private static void lock(Minecraft game) {
        driver = game.player;
        previous = driver.input;
        driver.input = LOCKED;
        driver.setSprinting(false);
        game.gameMode.stopDestroyBlock();
        clear(game.options);
    }

    private static void receive(RideStatus next) {
        var game = Minecraft.getInstance();
        if (next.end()) {
            if (RideClient.active() && next.token().equals(RideClient.status().token())) reset();
            return;
        }
        if (game.player == null) return;
        if (!RideClient.active() || !next.token().equals(RideClient.status().token())) {
            reset();
            lock(game);
        }
        RideClient.receive(next);
    }

    private static void receive(DriveStatus next) {
        var game = Minecraft.getInstance();
        if (next.mode() == Mode.END) {
            reset();
            return;
        }
        if (next.token().equals(released) || game.player == null) return;
        if (status == null || !next.token().equals(status.token())) {
            reset();
            if (next.mode() == Mode.DRIVE) {
                if (CourseRenderer.active() != null) view = DriveCamera.View.CHASE;
                lock(game);
            }
        }
        if (next.condition() == Condition.ROLLING && view == DriveCamera.View.ONBOARD) {
            view = DriveCamera.View.CHASE;
        }
        status = next;
    }

    private static void tick(Minecraft game) {
        boolean exit = clicked(RELEASE);
        boolean pack = clicked(STORE);
        boolean confirm = clicked(CONNECT);
        boolean cycle = clicked(VIEW);
        boolean recover = clicked(RESET);
        boolean tip = clicked(ROLL);
        boolean honk = clicked(HONK);
        boolean changeFlight = clicked(FLIGHT_MODE);
        clicked(LOWER);
        boolean home = clicked(HANDBOOK);
        boolean undo = clicked(UNDO);
        boolean edge = clicked(EDGE);
        if (RideClient.active()) {
            if (game.player != driver || game.level == null) reset();
            else if (game.isPaused() || game.gui.screen() != null || game.gui.overlay() != null) suspend();
            else {
                suspended = false;
                if (cycle) RideClient.cycle();
                if (changeFlight) RideClient.toggleCruise();
                boolean cruise = RideClient.cruising();
                boolean dismount = game.options.keyShift.isDown() && !(cruise && descendOnSneak(game.options));
                if (exit || pack || dismount) send(PACK);
                else send(recover ? RECOVER : cruise ? flight(game.options) : sample(game.options));
            }
            return;
        }
        SiteInput.capture(game);
        if (SitePreview.active()) {
            if (game.player == null || game.level == null) SiteInput.clear();
            else if (game.gui.screen() == null && game.gui.overlay() == null && !game.isPaused()) {
                SitePreview.current().keys(home, exit, recover, edge, confirm);
            }
            return;
        }
        if (Building.active()) {
            Building.tick(game, home, exit, recover, undo, confirm);
            return;
        }
        if (home && status == null && game.player != null && game.hasSingleplayerServer()
                && game.gui.screen() == null && game.gui.overlay() == null) {
            game.player.connection.sendCommand("vroomkit");
        }
        if (status == null) return;
        if (game.level == null || game.player == null || (driver != null && game.player != driver)) {
            reset();
            return;
        }
        if (game.isPaused() || game.gui.screen() != null || game.gui.overlay() != null) {
            suspend();
            return;
        }
        suspended = false;
        age++;
        if (status.mode() == Mode.PARK) {
            // A parked driver may have selected the other kit. Keep the binding until the server accepts.
            if (pack) send(PACK);
            else if (confirm) send(CONFIRM);
            return;
        }
        if (CourseRenderer.active() != null && !exit && (pack || confirm)) {
            send(pack ? PACK : CONFIRM);
            return;
        }
        if (exit || (pack && status.mode() == Mode.DRIVE)) {
            send(exit ? EXIT : PACK);
            // Give control back before waiting for the server's destination message.
            var token = status.token();
            reset();
            released = token;
        } else if (driver != null) {
            if (cycle) view = view.next();
            if (honk) send(HORN);
            int keys = sample(game.options);
            if (recover) send(RECOVER);
            else if (tip) send(TIP);
            else send(keys | sight(game, keys));
        } else if (confirm) {
            send(CONFIRM);
        }
    }

    private static int sight(Minecraft game, int keys) {
        if (!(game.level.getEntity(status.display()) instanceof Display.ItemDisplay car)) return NO_VIEW;
        double yaw = Math.toRadians(car.getYRot() - 180);
        double sign = status.speed() < 0 || (status.speed() == 0 && (keys & REVERSE) != 0) ? -1 : 1;
        if (!visible(game, car, yaw, 0) || !visible(game, car, yaw, sign * DrivingRange.brakeAhead(status.speed()))) {
            return NO_VIEW;
        }
        return visible(game, car, yaw, sign * DrivingRange.WARNING) ? 0 : VIEW_EDGE;
    }

    private static boolean visible(Minecraft game, Display.ItemDisplay car, double yaw, double distance) {
        int x = Mth.floor(car.getX() + Math.cos(yaw) * distance) >> 4;
        int z = Mth.floor(car.getZ() + Math.sin(yaw) * distance) >> 4;
        return game.level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null;
    }

    private static void suspend() {
        if (driver == null || suspended || Minecraft.getInstance().getConnection() == null) return;
        suspended = true;
        send(SUSPEND);
    }

    private static void send(int keys) {
        var token = RideClient.active() ? RideClient.status().token() : status.token();
        ClientPacketDistributor.sendToServer(new DriveInput(token, ++sequence, keys));
    }

    private static void disconnect() {
        StudioScreen.clearSelection();
        SiteInput.clear();
        CourseRenderer.clear();
        ToyRenderer.clear();
        reset();
    }

    private static void reset() {
        RideClient.reset();
        if (driver != null) {
            if (driver.input == LOCKED) driver.input = previous;
            clear(Minecraft.getInstance().options);
        }
        suspended = false;
        previous = null;
        driver = null;
        status = null;
        released = null;
        aiming = false;
        age = sequence = 0;
        view = DriveCamera.View.EYES;
    }

    public static boolean seatedView() { return RideClient.detached(); }
    public static float bank() { return RideClient.roll(); }

    public static DriveCamera.Pose camera(float partialTick) {
        var game = Minecraft.getInstance();
        if (driver == null || driver != game.player || game.level == null) return null;
        if (RideClient.active()) return RideClient.camera(driver);
        var entity = game.level.getEntity(status.display());
        return DriveCamera.pose(view, driver, entity instanceof Display.ItemDisplay car ? car : null, partialTick);
    }
}
