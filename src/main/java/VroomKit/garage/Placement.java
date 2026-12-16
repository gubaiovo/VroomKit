package VroomKit.garage;

import VroomKit.challenge.BuildOffer;
import VroomKit.challenge.BuildOffer.Action;
import VroomKit.challenge.BuildOffer.Mode;
import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.CourseBook.Problem;
import VroomKit.challenge.Footprint;
import VroomKit.challenge.Footprint.Edge;
import VroomKit.challenge.LocalWork;
import VroomKit.challenge.Span;
import VroomKit.challenge.ToyLayout;
import VroomKit.garage.Projects.Build;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Only the host ray or a server interaction can choose a support. A new survey expires the previous ticket. */
final class Placement {
    private static final Map<MinecraftServer, Selection> SELECTIONS = new IdentityHashMap<>();
    private static final Map<MinecraftServer, Offer> OFFERS = new IdentityHashMap<>();

    private record Session(ServerPlayer player, ServerLevel level, int until) {
        Session(ServerPlayer player) { this(player, player.level(), player.level().getServer().getTickCount() + 2400); }
        boolean matches(ServerPlayer next) {
            return next == player && player.level() == level && level.getServer().getTickCount() <= until;
        }
    }

    private record Selection(Session session, ItemStack kit, Consumer<BlockPos> place) {}
    private record Snap(BlockPos point, Edge edge, boolean aimed, ProjectStore preview) {}
    private record Offer(Session session, BuildOffer view, Build previous, Build order, BlockPos fixed, ItemStack kit,
                         LocalWork.Key key, Snap snap) {}

    private Placement() {}

    static void stop(MinecraftServer server) {
        var old = SELECTIONS.remove(server);
        if (old != null && old.kit == null && !old.session.player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(old.session.player, new BuildOffer.Aiming(false));
        }
        OFFERS.remove(server);
    }

    static void tick(MinecraftServer server) {
        var selection = SELECTIONS.get(server);
        if (selection == null) return;
        var player = selection.session.player;
        if (!selection.session.matches(player) || !DriveServer.allowed(player) || DriveServer.busy(player)) {
            stop(server);
        } else if (selection.kit == null && server.getTickCount() % 35 == 0) {
            player.sendOverlayMessage(text("choose"));
        }
    }

    private static void target(Selection selection) {
        var player = selection.session.player;
        SELECTIONS.put(player.level().getServer(), selection);
        if (selection.kit == null) PacketDistributor.sendToPlayer(player, new BuildOffer.Aiming(true));
        player.sendOverlayMessage(text(selection.kit == null ? "choose" : "move_end"));
    }

    static void pin(ServerPlayer player, BlockPos point) {
        if (!Pages.ready(player)) return;
        if (!player.isWithinBlockInteractionRange(point.below(), 0)) return;
        var server = player.level().getServer();
        var next = SELECTIONS.remove(server);
        var stack = player.getMainHandItem();
        if (next == null || !next.session.matches(player) || player.isShiftKeyDown() || next.kit != stack) {
            stop(server);
            SELECTIONS.put(server, bridge(player, point, null, stack));
            player.sendOverlayMessage(text("first", point.below().toShortString()));
            return;
        }
        next.place.accept(point);
    }

    /** Re-aiming a placement never costs an item. Empty-hand sneak-use is reserved for an existing support. */
    static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || !DriveServer.allowed(player) || DriveServer.busy(player)) return;
        var server = player.level().getServer();
        if (SiteEditor.editing(player)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        var start = event.getPos().above();
        var selection = SELECTIONS.get(server);
        if (selection != null && selection.kit == null && selection.session.matches(player)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            if (!player.isShiftKeyDown() && event.getFace() != Direction.UP) {
                player.sendOverlayMessage(text("top"));
                return;
            }
            stop(server);
            if (player.isShiftKeyDown()) player.sendOverlayMessage(text("cancelled"));
            else if (Pages.ready(player)) selection.place.accept(start);
            return;
        }
        if (event.getFace() != Direction.UP || !player.getMainHandItem().isEmpty() || !player.isShiftKeyDown()) return;
        UUID id = ToySites.find(player, start);
        if (id == null) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (Pages.ready(player)) recover(player, id, start);
    }

    static void aim(ServerPlayer player, Consumer<BlockPos> place) {
        stop(player.level().getServer());
        target(new Selection(new Session(player), null, place));
    }

    static void aim(ServerPlayer player, LocalWork.Key key, int turns, Mode mode) {
        aim(player, at -> {
            try {
                var db = new ProjectStore(player);
                var entry = db.shelf().find(key);
                if (entry != null) design(player, db, entry.work(), at, turns, mode);
            } catch (WorldFile.Fault fault) {
                CourseJournal.report(player, fault);
            }
        });
    }

    private static Selection bridge(ServerPlayer player, BlockPos fixed, Build old, ItemStack kit) {
        return new Selection(new Session(player), kit, at -> {
            try {
                var db = new ProjectStore(player);
                var layout = ToyLayout.bridge(new Span(fixed, at));
                view(player, db, layout, old == null ? Mode.PLACE : Mode.MOVE, old, fixed, kit, null, 0);
            } catch (WorldFile.Fault fault) {
                CourseJournal.report(player, fault);
            }
        });
    }

    static void design(ServerPlayer player, ProjectStore db, LocalWork work, BlockPos at, int turns, Mode mode) {
        design(player, db, work, at, turns, mode, null, null);
    }

    private static void design(ServerPlayer player, ProjectStore db, LocalWork work, BlockPos at, int turns,
                               Mode mode, Edge edge, UUID previous) {
        if (work.design() instanceof LocalWork.Body || db.shelf().match(work) != WorkShelf.Match.SAME) return;
        boolean aimed = at != null;
        // A start while looking into the sky has no confirmable target. Send the design for the next ray.
        if (!aimed) at = player.blockPosition();
        var build = Build.make(work, dimension(player), at, turns);
        Snap snap = null;
        // Anchor the full footprint even for a route-only build. Scenery will fit the same plan later.
        if (build.rotated(db.shelf()) instanceof LocalWork.Road road) {
            var area = Footprint.of(road.track());
            if (edge == null) edge = area.near(player.getX() - at.getX() - .5, player.getZ() - at.getZ() - .5);
            snap = new Snap(at, edge, aimed, db);
            var origin = mode.planning() ? area.drawingOrigin(at, edge, road.track()) : area.origin(at, edge);
            build = Build.make(work, dimension(player), origin, turns);
        }
        if (mode.roadOnly()) {
            if (!(work.design() instanceof LocalWork.Road road) || !road.hasScenery()) return;
            build = build.switchLayer(db.shelf());
        }
        view(player, db, ToySites.layout(build, db.shelf()), mode,
                null, null, null, work.key(), turns, snap, previous);
    }

    static void recover(ServerPlayer player, UUID id, BlockPos clicked) {
        try {
            var db = new ProjectStore(player);
            var old = db.state().builds().stream().filter(b -> b.id().equals(id)
                    && dimension(player).equals(b.dimension())).findFirst().orElse(null);
            if (old == null) return;
            var layout = ToySites.layout(old, db.shelf());
            var other = old.end() == null ? null : old.anchor().pos().equals(clicked) ? old.end().pos() : old.anchor().pos();
            view(player, db, layout, Mode.RECOVER, old, other, null, old.key(), old.turns());
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
        }
    }

    private static String dimension(ServerPlayer player) { return player.level().dimension().identifier().toString(); }

    private static Check check(ServerPlayer player, ToyLayout layout, Mode mode, Build old, Snap snap) {
        if (mode == Mode.RECOVER || mode == Mode.STRIP) return Check.CLEAR;
        if (snap != null && !snap.aimed) return new Check(Problem.REACH, snap.point);
        return ToySites.inspect(player, layout, old == null ? null : old.id(), snap == null ? null : snap.point);
    }

    private static Build order(ServerPlayer player, ProjectStore db, Mode mode, Build old, ToyLayout layout,
                               LocalWork.Key key, int turns) {
        if (mode == Mode.RECOVER) return old;
        if (mode.changing()) return old.switchLayer(db.shelf());
        if (key == null) return Build.bridge(dimension(player), layout.span());
        var build = Build.make(db.shelf().find(key).work(), dimension(player), layout.origin(), turns);
        return mode.roadOnly() ? build.switchLayer(db.shelf()) : build;
    }

    private static void view(ServerPlayer player, ProjectStore db, ToyLayout layout, Mode mode, Build old,
                             BlockPos fixed, ItemStack kit, LocalWork.Key key, int turns) {
        view(player, db, layout, mode, old, fixed, kit, key, turns, null, null);
    }

    private static void view(ServerPlayer player, ProjectStore db, ToyLayout layout, Mode mode, Build old,
                             BlockPos fixed, ItemStack kit, LocalWork.Key key, int turns, Snap snap, UUID previous) {
        var server = player.level().getServer();
        stop(server);
        var issue = check(player, layout, mode, old, snap);
        int count = 0, missing = 0;
        boolean full = false;
        String title = key == null ? "" : db.shelf().find(key).work().title();
        Build order = null;
        if (mode.planning()) {
            order = order(player, db, mode, old, layout, key, turns);
        } else if (mode != Mode.MOVE && issue.clear()) {
            boolean removing = mode == Mode.RECOVER;
            order = order(player, db, mode, old, layout, key, turns);
            var q = db.quote(order, removing);
            full = q.full();
            missing = q.missing().values().stream().mapToInt(Integer::intValue).sum();
            count = db.state().charge(order, removing).values().stream().mapToInt(Math::abs).sum();
        }
        boolean layers = mode == Mode.RECOVER && old.switchLayer(db.shelf()) != null;
        var replacing = old == null ? ToyLayout.Update.CLEAR : old.id();
        var view = new BuildOffer(UUID.randomUUID(), replacing, layout, title, mode, issue, count, missing, full,
                layers, snap == null ? null : snap.edge, snap == null || !snap.aimed ? null : snap.point, turns, previous);
        OFFERS.put(server, new Offer(new Session(player), view, old, order, fixed, kit, key, snap));
        PacketDistributor.sendToPlayer(player, view);
    }

    static void layer(ServerPlayer player, ProjectStore db, Build current) {
        var next = current.switchLayer(db.shelf());
        if (next == null) {
            player.sendOverlayMessage(text("expired"));
            return;
        }
        view(player, db, ToySites.layout(next, db.shelf()), next.roadOnly() ? Mode.STRIP : Mode.ATTACH,
                current, null, null, next.key(), next.turns());
    }

    static void handle(ServerPlayer player, BuildOffer.Reply reply) {
        var server = player.level().getServer();
        var offer = OFFERS.get(server);
        if (offer == null || !offer.view.token().equals(reply.token())) {
            PacketDistributor.sendToPlayer(player, new BuildOffer.Closed(reply.token()));
            return;
        }
        try {
            respond(player, offer, reply);
        } finally {
            if (offer.view.live() && !OFFERS.containsKey(server)) {
                PacketDistributor.sendToPlayer(player, new BuildOffer.Closed(reply.token()));
            }
        }
    }

    private static void respond(ServerPlayer player, Offer offer, BuildOffer.Reply reply) {
        var server = player.level().getServer();
        stop(server);
        if (reply.action() == Action.CANCEL) return;
        if (!offer.session.matches(player) || !Pages.ready(player)
                || offer.kit != null && offer.kit != player.getMainHandItem()) {
            player.sendOverlayMessage(text("expired"));
            return;
        }
        try {
            // Reuse the read-only snapshot while looking around. Confirmations always reopen the ledger.
            var action = reply.action();
            var snap = offer.snap;
            var db = snap != null && action.adjusts() ? snap.preview : new ProjectStore(player);
            if (offer.previous != null && !db.state().builds().contains(offer.previous)) {
                player.sendOverlayMessage(text("expired"));
                return;
            }
            var layout = offer.view.layout();
            var mode = offer.view.mode();
            int turns = offer.view.turns();
            if (snap != null && action != Action.BACK) {
                var cursor = BuildOffer.support(player);
                boolean moved = !snap.aimed || !snap.point.equals(cursor);
                if (action.adjusts() || moved) {
                    // A click in flight never commits a different location, even if it is valid too.
                    var edge = action == Action.FOLLOW ? null : action == Action.EDGE ? snap.edge.next(true) : snap.edge;
                    var entry = db.shelf().find(offer.key);
                    if (entry == null) {
                        player.sendOverlayMessage(text("expired"));
                        return;
                    }
                    design(player, db, entry.work(), cursor,
                            action == Action.ROTATE ? (turns + 1) & 3 : turns, mode, edge, offer.view.token());
                    return;
                }
            }
            if (action == Action.EDIT && offer.view.canEdit()) {
                if (mode == Mode.RECOVER) SiteEditor.start(player, db, offer.previous, true);
                else if (snap != null && player.isWithinBlockInteractionRange(snap.point.below(), 0)) {
                    var latest = check(player, layout, mode, null, snap);
                    if (BuildOffer.permitsDrawing(latest)) SiteEditor.start(player, db, offer.order, false);
                    else view(player, db, layout, mode, null, null, null, offer.key, turns, snap, offer.view.token());
                } else player.sendOverlayMessage(text("expired"));
            } else if (reply.action() == Action.BACK) {
                if (mode.changing()) recover(player, offer.previous.id(), null);
                else StudioPage.resume(player, mode.placing() ? offer.key : null, offer.previous, turns, mode.roadOnly());
            } else if (reply.action() == Action.LAYER && mode == Mode.RECOVER && offer.view.canLayer()) {
                layer(player, db, offer.previous);
            } else if (mode.placing() && offer.key != null && action == Action.ROTATE) {
                design(player, db, db.shelf().find(offer.key).work(), layout.origin(), (turns + 1) & 3,
                        mode, null, offer.view.token());
            } else if (reply.action() == Action.RETARGET && (mode.placing() || offer.fixed != null)) {
                if (offer.key != null) aim(player, offer.key, turns, mode);
                else target(bridge(player, offer.fixed, offer.previous, offer.kit));
            } else if (reply.action() == Action.CONFIRM && offer.view.ready()
                    && check(player, layout, mode, offer.previous, snap).clear()) {
                if (mode == Mode.MOVE) db.relocate(offer.previous, layout.span());
                else {
                    boolean removing = mode == Mode.RECOVER;
                    if (mode.changing() && !offer.order.equals(offer.previous.switchLayer(db.shelf()))) {
                        player.sendOverlayMessage(text("expired"));
                        return;
                    }
                    if (!db.commit(offer.order, removing)) {
                        player.sendSystemMessage(text("changed"));
                        return;
                    }
                }
                ToySites.changed(player, db.state(), mode == Mode.MOVE ? offer.previous.id() : offer.order.id());
                if (mode == Mode.RECOVER || mode == Mode.STRIP) {
                    StudioPage.returned(player, offer.previous, offer.view.title(), offer.view.materials());
                }
                player.sendSystemMessage(text(switch (mode) {
                    case RECOVER -> "returned";
                    case MOVE -> "moved";
                    case STRIP -> "stripped";
                    case ATTACH -> "attached";
                    default -> "placed";
                }, offer.view.materials(), offer.view.title()));
            } else view(player, db, layout, mode, offer.previous, offer.fixed, offer.kit, offer.key, turns, snap,
                    snap != null || action == Action.UPDATE ? offer.view.token() : null);
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
        }
    }

    static Component text(String key, Object... args) { return Component.translatable("vroomkit.place." + key, args); }
}
