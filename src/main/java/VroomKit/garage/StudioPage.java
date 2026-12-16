package VroomKit.garage;

import VroomKit.challenge.BuildOffer;
import VroomKit.challenge.LocalWork;
import VroomKit.challenge.LocalWork.*;
import VroomKit.challenge.Official;
import VroomKit.challenge.Studio;
import VroomKit.challenge.Studio.*;
import VroomKit.challenge.WorkCodec;
import VroomKit.challenge.WorkFiles;
import VroomKit.garage.Projects.Build;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;
import static net.minecraft.commands.arguments.IntegerArgument.getInteger;
import static net.minecraft.commands.arguments.IntegerArgument.integer;

/** A button names a row on a specific page. Imports, edits and placements each require a fresh confirmation. */
public final class StudioPage {
    private static final Map<MinecraftServer, Session> OPEN = new IdentityHashMap<>();

    private record LastRefund(UUID owner, String dimension, Refund receipt) {}
    private static final Map<MinecraftServer, LastRefund> RETURNS = new IdentityHashMap<>();

    private record Session(ServerPlayer player, ServerLevel level, int until, Studio view,
                           List<?> items, LocalWork work, Build track) {}

    private final ServerPlayer player;
    private final MinecraftServer server;
    private final ProjectStore db;
    private final WorkFiles files;
    private final String dimension;

    private StudioPage(ServerPlayer player) {
        this.player = player;
        server = player.level().getServer();
        db = new ProjectStore(player);
        files = new WorkFiles(server.getServerDirectory());
        dimension = player.level().dimension().identifier().toString();
    }

    public static LiteralArgumentBuilder<CommandSourceStack> commands() {
        return literal("works").executes(ctx -> {
            open(ctx.getSource().getPlayerOrException(), null);
            return 1;
        }).then(literal("sites").executes(ctx -> {
            var player = ctx.getSource().getPlayerOrException();
            if (!Pages.ready(player)) return 0;
            Placement.stop(player.level().getServer());
            try {
                new StudioPage(player).list(Tab.SITES, 0, "");
                return 1;
            } catch (WorldFile.Fault fault) {
                CourseJournal.report(player, fault);
                return 0;
            }
        })).then(literal("course").then(argument("index", integer(0, Official.ALL.size() - 1)).executes(ctx -> {
            var player = ctx.getSource().getPlayerOrException();
            if (!LocalRules.challenges(player)) return 0;
            example(player, Official.ALL.get(getInteger(ctx, "index")));
            return 1;
        })));
    }

    static void stop(MinecraftServer server) {
        OPEN.remove(server);
        RETURNS.remove(server);
    }

    static void returned(ServerPlayer player, Build build, String title, int amount) {
        if (amount <= 0) return;
        var receipt = new Refund(title, build.anchor().pos(), amount);
        RETURNS.put(player.level().getServer(), new LastRefund(player.getUUID(), build.dimension(), receipt));
    }

    static void open(ServerPlayer player, Vehicle car) {
        if (!Pages.ready(player)) return;
        Placement.stop(player.level().getServer());
        try {
            var page = new StudioPage(player);
            if (car == null) page.list(Tab.SHELF, 0, "");
            else if (car.owner().equals(player.getUUID()) && car.state() == Vehicle.State.BOXED) {
                var spec = car.spec();
                var design = new Body(spec.body(), GarageDialogs.colorId(spec.paint()), spec.tuning());
                var source = page.db.state().builds().stream().filter(b -> car.id().equals(b.car()))
                        .findFirst().map(b -> b.work(page.db.shelf())).orElse(null);
                var work = source == null ? new LocalWork(Key.fresh(), car.name(), "", null, design)
                        : source.fork(car.name(), "", design);
                page.show(Tab.SHELF, 0, Mode.SHELL, work, "");
            }
        } catch (WorldFile.Fault issue) {
            CourseJournal.report(player, issue);
        }
    }

    static void example(ServerPlayer player, Official stage) {
        if (!Pages.ready(player)) return;
        Placement.stop(player.level().getServer());
        try {
            new StudioPage(player).incoming(Tab.SHELF, 0, LocalWork.example(stage));
        } catch (WorldFile.Fault issue) {
            CourseJournal.report(player, issue);
        }
    }

    static void resume(ServerPlayer player, Key key, Build site, int turns, boolean roadOnly) {
        var page = new StudioPage(player);
        if (key != null) {
            var shelf = page.db.shelf();
            var entry = shelf.find(key);
            if (entry == null) return;
            int number = shelf.entries().reversed().indexOf(entry) / Studio.PAGE;
            page.show(Tab.SHELF, number, Mode.DETAIL, entry.work(), "", List.of(), new Resume(turns, roadOnly));
        } else {
            var sites = page.db.state().builds().reversed().stream()
                    .filter(b -> page.dimension.equals(b.dimension())).toList();
            page.list(Tab.SITES, site == null ? 0 : sites.indexOf(site) / Studio.PAGE, "");
        }
    }

    private void send(Studio view, List<?> items, LocalWork work, Build track) {
        var session = new Session(player, player.level(), server.getTickCount() + 18000, view, List.copyOf(items), work, track);
        OPEN.put(server, session);
        PacketDistributor.sendToPlayer(player, view);
    }

    /** Give the home screen the same ticket as opening this work from the shelf. Never guess between sites. */
    static Studio featured(ServerPlayer player) {
        var page = new StudioPage(player);
        var suggestion = page.db.state().suggest(page.dimension);
        if (suggestion == null) return null;
        var session = page.details(Tab.SHELF, suggestion.index() / Studio.PAGE, Mode.DETAIL,
                suggestion.work(), "", List.of(), null, suggestion.ongoing());
        OPEN.put(page.server, session);
        return session.view;
    }

    private void list(Tab tab, int number, String notice) {
        List<?> entries;
        try {
            entries = switch (tab) {
                case SHELF -> db.shelf().entries().reversed();
                case FILES -> files.names();
                case SITES -> db.state().builds().reversed().stream().filter(b -> dimension.equals(b.dimension())).toList();
            };
        } catch (IOException | java.io.UncheckedIOException io) {
            entries = List.of();
            notice = "io";
        }
        int pages = Math.max(1, Math.ceilDiv(entries.size(), Studio.PAGE));
        int page = Math.clamp(number, 0, pages - 1);
        var items = entries.subList(page * Studio.PAGE, Math.min(entries.size(), (page + 1) * Studio.PAGE));
        var rows = new ArrayList<Row>();
        for (var item : items) {
            switch (item) {
                case WorkShelf.Entry entry -> {
                    var work = entry.work();
                    rows.add(new Row(work.design().kind(), work.title(), work.key().code() + "  r" + work.key().revision()));
                }
                case String name -> rows.add(new Row("file", name, ""));
                case Build site -> {
                    var work = site.key() == null ? null : site.work(db.shelf());
                    rows.add(new Row(work == null ? "span" : work.design().kind(),
                            work == null ? "" : work.title(), site.anchor().pos().toShortString()));
                }
                default -> throw new IllegalStateException();
            }
        }
        var last = RETURNS.get(server);
        var refund = tab == Tab.SITES && last != null && last.owner.equals(player.getUUID())
                && last.dimension.equals(dimension) ? last.receipt : null;
        send(new Studio(UUID.randomUUID(), tab, page, pages, rows, Mode.LIST, "", false, false,
                Map.of(), false, notice, null, null, refund), items, null, null);
    }

    private void show(Tab tab, int page, Mode mode, LocalWork work, String notice) {
        show(tab, page, mode, work, notice, List.of());
    }

    private void show(Tab tab, int page, Mode mode, LocalWork work, String notice, List<Row> alternatives) {
        show(tab, page, mode, work, notice, alternatives, null);
    }

    private void show(Tab tab, int page, Mode mode, LocalWork work, String notice, List<Row> alternatives, Resume resume) {
        var session = details(tab, page, mode, work, notice, alternatives, resume, null);
        OPEN.put(server, session);
        PacketDistributor.sendToPlayer(player, session.view);
    }

    private Session details(Tab tab, int page, Mode mode, LocalWork work, String notice, List<Row> alternatives,
                            Resume resume, Build ongoing) {
        var shelf = db.shelf();
        var source = mode == Mode.DETAIL ? shelf : WorkShelf.empty(player.getUUID()).accept(work);
        var costs = db.quote(source, Build.make(work, dimension, BlockPos.ZERO, 0), false);
        // Offer a single unfinished site. Default to scenery only if another complete road is unaffordable.
        var track = ongoing != null ? ongoing
                : resume == null && mode == Mode.DETAIL ? db.state().trackFor(work, dimension) : null;
        if (ongoing == null && track != null && track.fitted() == null && work.design() instanceof Road road
                && road.roadOnly().bill().keySet().stream().noneMatch(costs.missing()::containsKey)) track = null;
        var addition = track == null ? null : new Addition(track.anchor().pos(), track.turns(), track.fitted(),
                work.key().equals(track.key()));
        var view = new Studio(UUID.randomUUID(), tab, page, 1, alternatives, mode, work.json(),
                mode == Mode.DETAIL && shelf.canRevise(work), shelf.source(work) == WorkShelf.Source.UNVERIFIED,
                costs.missing(), costs.full(), notice, addition, resume, null);
        return new Session(player, player.level(), server.getTickCount() + 18000, view, List.of(), work, track);
    }

    private void incoming(Tab tab, int page, WorkCodec.Preview preview) {
        if (preview.replacements().isEmpty()) {
            incoming(tab, page, preview.work());
            return;
        }
        var rows = preview.replacements().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(e -> new Row("substitute", e.getKey(), e.getValue().item)).toList();
        show(tab, page, Mode.SUBSTITUTE, preview.work(), "", rows);
    }

    private void accept(Session session, int choice) {
        boolean roadOnly = (choice & Studio.ROAD_ONLY) != 0;
        var view = session.view;
        if (view.mode() != Mode.IMPORT && view.mode() != Mode.SUBSTITUTE) return;
        var work = session.work;
        var shelf = db.shelf();
        if (roadOnly || view.mode() == Mode.SUBSTITUTE) {
            if (!(work.design() instanceof Road road) || !road.hasScenery()) return;
            work = shelf.copyOf(work, roadOnly ? road.roadOnly() : road);
            if (shelf.match(work) == WorkShelf.Match.NEW) db.save(shelf.create(work));
        } else db.save(shelf.accept(work));
        detail(work, 0, roadOnly ? "road_imported" : "imported", choice & 3);
    }

    private void detail(LocalWork work, int page, String notice, int choice) {
        boolean roadOnly = (choice & Studio.ROAD_ONLY) != 0 && work.design() instanceof Road road && road.hasScenery();
        int turns = work.design() instanceof LocalWork.Body ? 0 : choice & 3;
        var resume = turns == 0 && !roadOnly ? null : new Resume(turns, roadOnly);
        show(Tab.SHELF, page, Mode.DETAIL, work, notice, List.of(), resume);
    }

    private void incoming(Tab tab, int page, LocalWork work) {
        switch (db.shelf().match(work)) {
            case NEW -> show(tab, page, Mode.IMPORT, work, "");
            case SAME -> show(tab, page, Mode.DETAIL, work, "same");
            case CONFLICT -> show(tab, page, Mode.CONFLICT, work, "conflict");
        }
    }

    private void save(Session session, Request request) {
        var draft = LocalWork.read(request.document());
        var base = session.work;
        var mode = session.view.mode();
        var shelf = db.shelf();
        LocalWork stored;
        if (request.action() == Action.CREATE && mode == Mode.LIST && !(draft.design() instanceof Body)) {
            stored = new LocalWork(Key.fresh(), draft.title(), draft.credit(), null, draft.design());
        } else if (request.action() == Action.CREATE && mode == Mode.SHELL) {
            stored = new LocalWork(base.key(), draft.title(), draft.credit(), base.parent(), base.design());
        } else if (base != null && (mode == Mode.DETAIL || mode == Mode.CONFLICT)
                && draft.compatible(base)) {
            if (request.action() == Action.REVISE && session.view.revisable() && shelf.canRevise(base)) {
                stored = base.revise(draft.title(), draft.credit(), draft.design());
                db.save(shelf.revise(base, stored));
                show(Tab.SHELF, 0, Mode.DETAIL, stored, "saved");
                return;
            }
            if (request.action() != Action.FORK) throw new IllegalArgumentException();
            stored = base.fork(draft.title(), draft.credit(), draft.design());
        } else throw new IllegalArgumentException();
        db.save(shelf.create(stored));
        show(Tab.SHELF, 0, Mode.DETAIL, stored, "saved");
    }

    private void construct(Session session, int turns, boolean roadOnly, boolean plan) {
        var work = session.work;
        if (plan && !(work.design() instanceof Road)) return;
        if (roadOnly && (!(work.design() instanceof Road road) || !road.hasScenery())) return;
        if (work.design() instanceof Body) {
            if (!session.view.missing().isEmpty() || session.view.full()
                    || !db.commit(Build.make(work, dimension, BlockPos.ZERO, 0), false)) {
                show(session.view.tab(), session.view.page(), Mode.DETAIL, work, "changed");
            } else player.sendSystemMessage(Component.translatable("vroomkit.studio.made", work.title()));
            return;
        }
        var mode = plan ? roadOnly ? BuildOffer.Mode.PLAN_ROAD : BuildOffer.Mode.PLAN
                : roadOnly ? BuildOffer.Mode.ROAD : BuildOffer.Mode.PLACE;
        var at = BuildOffer.support(player);
        if (at != null || work.design() instanceof Road) {
            Placement.design(player, db, work, at, turns, mode);
        } else Placement.aim(player, work.key(), turns, mode);
    }

    private void act(Session session, Request request) throws IOException {
        var view = session.view;
        var work = session.work;
        switch (request.action()) {
            case SHELF, FILES, SITES -> list(Tab.valueOf(request.action().name()), request.index(), "");
            case PICK -> {
                if (request.index() < 0 || request.index() >= session.items.size()) return;
                switch (session.items.get(request.index())) {
                    case WorkShelf.Entry entry -> show(view.tab(), view.page(), Mode.DETAIL, entry.work(), "");
                    case String file -> incoming(view.tab(), view.page(), files.preview(file));
                    case Build build -> Placement.recover(player, build.id(), build.end() == null ? null : build.end().pos());
                    default -> throw new IllegalStateException();
                }
            }
            case DROP -> incoming(view.tab(), view.page(), WorkCodec.preview(request.document()));
            case CREATE, REVISE, FORK -> save(session, request);
            case ACCEPT -> accept(session, request.index());
            case ATTACH -> {
                if (view.mode() != Mode.DETAIL || session.track == null || session.track.fitted() != null) return;
                if (!session.track.equals(db.state().trackFor(work, dimension))) {
                    player.sendOverlayMessage(Placement.text("expired"));
                    return;
                }
                Placement.layer(player, db, session.track);
            }
            case BUILD, EXPORT, PLAN -> {
                if (view.mode() != Mode.DETAIL || db.shelf().match(work) != WorkShelf.Match.SAME) return;
                if (request.action() == Action.PLAN && request.index() == -1) {
                    if (session.track == null || !work.key().equals(session.track.key())
                            || !session.track.equals(db.state().trackFor(work, dimension))) {
                        player.sendOverlayMessage(Placement.text("expired"));
                        return;
                    }
                    SiteEditor.start(player, db, session.track, true);
                } else if (request.action() != Action.EXPORT) {
                    construct(session, request.index() & 3, (request.index() & Studio.ROAD_ONLY) != 0,
                            request.action() == Action.PLAN);
                } else {
                    files.export(work);
                    detail(work, view.page(), "written", request.index());
                }
            }
            case CLOSE -> {}
        }
    }

    static void handle(ServerPlayer player, Request request) {
        var server = player.level().getServer();
        var session = OPEN.get(server);
        boolean dropped = request.action() == Action.DROP && request.token().equals(Studio.DROP);
        if (!dropped && (session == null || session.player != player || !session.view.token().equals(request.token()))) return;
        OPEN.remove(server);
        if (request.action() == Action.CLOSE || !Pages.ready(player)) return;
        if (!dropped && (session.level != player.level() || session.until < server.getTickCount())) {
            player.sendOverlayMessage(Placement.text("expired"));
            return;
        }
        try {
            var page = new StudioPage(player);
            var tab = dropped ? Tab.FILES : session.view.tab();
            int number = dropped ? 0 : session.view.page();
            try {
                if (dropped) page.incoming(tab, number, WorkCodec.preview(request.document()));
                else page.act(session, request);
            } catch (WorkCodec.Invalid bad) {
                page.list(tab, number, "reject." + bad.issue.name().toLowerCase(Locale.ROOT));
            } catch (FileAlreadyExistsException exists) {
                page.show(tab, number, Mode.DETAIL, session.work, "exists");
            } catch (IllegalArgumentException bad) {
                page.list(tab, number, "changed");
            } catch (IOException io) {
                page.list(tab, number, "io");
            }
        } catch (WorldFile.Fault issue) {
            CourseJournal.report(player, issue);
        }
    }
}
