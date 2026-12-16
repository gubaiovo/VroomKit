package VroomKit.garage;

import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.Footprint;
import VroomKit.challenge.LocalWork;
import VroomKit.challenge.SiteAim;
import VroomKit.challenge.SiteEdit;
import VroomKit.challenge.SiteEdit.Action;
import VroomKit.challenge.SiteEdit.Note;
import VroomKit.challenge.SiteEdit.Request;
import VroomKit.challenge.SiteParts;
import VroomKit.challenge.SiteParts.Group;
import VroomKit.challenge.ToyLayout;
import VroomKit.challenge.Track.Part;
import VroomKit.garage.Projects.Build;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** A private host edits one site. Only its paid state is durable. Previews and undo rights end on exit. */
final class SiteEditor {
    private static final Map<MinecraftServer, SiteEditor> ACTIVE = new IdentityHashMap<>();
    private static final int HISTORY = 32;

    private final ServerPlayer player;
    private final ServerLevel level;
    private final Build seed;
    private final LocalWork source;
    private final ToyLayout plan;
    private final ArrayDeque<SiteParts> history = new ArrayDeque<>();
    private UUID token;
    private int expires;
    private SiteParts installed;
    private Build current;

    private SiteEditor(ServerPlayer player, Build seed, WorkShelf shelf, boolean resume) {
        this.player = player;
        this.level = player.level();
        this.seed = seed;
        source = seed.work(shelf);
        var road = seed.plan(shelf);
        for (int i = 0; i < seed.turns(); i++) road = road.clockwise();
        plan = ToyLayout.at(seed.anchor().pos(), road);
        installed = resume ? seed.installed(shelf) : SiteParts.EMPTY;
        current = resume ? seed : null;
    }

    static void start(ServerPlayer player, ProjectStore db, Build build, boolean resume) {
        if (build == null || build.key() == null || build.car() != null
                || !player.level().dimension().identifier().toString().equals(build.dimension())
                || !(build.work(db.shelf()).design() instanceof LocalWork.Road)
                || resume != db.state().builds().contains(build) || !Pages.ready(player)) return;
        var server = player.level().getServer();
        Placement.stop(server);
        GuideBook.close(player);
        var editor = new SiteEditor(player, build, db.shelf(), resume);
        ACTIVE.put(server, editor);
        editor.respond(resume ? Note.RESUMED : build.roadOnly() ? Note.OPEN_ROAD : Note.OPEN);
    }

    static boolean editing(ServerPlayer player) {
        var editor = ACTIVE.get(player.level().getServer());
        return editor != null && editor.player == player;
    }

    static void stop(MinecraftServer server, Note note) {
        var editor = ACTIVE.remove(server);
        if (editor != null && !editor.player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(editor.player, SiteEdit.closed(editor.seed.id(), note));
        }
    }

    private boolean valid() {
        return !player.hasDisconnected() && player.level() == level && DriveServer.allowed(player)
                && !DriveServer.busy(player) && level.getServer().getTickCount() <= expires;
    }

    static void tick(MinecraftServer server) {
        var editor = ACTIVE.get(server);
        if (editor != null && !editor.valid()) stop(server, Note.EXPIRED);
    }

    static void handle(ServerPlayer player, Request request) {
        var server = player.level().getServer();
        var editor = ACTIVE.get(server);
        if (editor == null || player != editor.player || !request.token().equals(editor.token)) return;
        if (request.action() == Action.EXIT) {
            stop(server, Note.CLOSED);
            return;
        }
        if (!editor.valid() || !Pages.ready(player)) {
            stop(server, Note.EXPIRED);
            return;
        }
        try {
            var db = new ProjectStore(player);
            var actual = db.state().builds().stream().filter(b -> b.id().equals(editor.seed.id())).findFirst().orElse(null);
            if (!Objects.equals(actual, editor.current) || db.shelf().match(editor.source) != WorkShelf.Match.SAME) {
                stop(server, Note.EXPIRED);
                return;
            }
            if (request.action() == Action.SAVE) editor.save(db, request.name());
            else editor.change(db, request);
        } catch (WorldFile.Fault fault) {
            stop(server, Note.EXPIRED);
            CourseJournal.report(player, fault);
        }
    }

    private void save(ProjectStore db, String name) {
        if (installed.empty()) {
            respond(Note.UNCHANGED);
            return;
        }
        try {
            var edited = installed.blueprint(seed.plan(db.shelf()).track());
            var copy = source.fork(name.strip(), "", new LocalWork.Road(edited));
            db.save(db.shelf().create(copy));
            respond(Note.SAVED);
        } catch (IllegalArgumentException invalid) {
            respond(Note.NAME);
        }
    }

    private BlockPos nearest() {
        var area = Footprint.of(plan.track());
        var offset = player.blockPosition().subtract(plan.origin());
        return plan.origin().offset(Math.clamp(offset.getX(), area.west(), area.east()), 0,
                Math.clamp(offset.getZ(), area.north(), area.south()));
    }

    private void change(ProjectStore db, Request request) {
        var action = request.action();
        var track = plan.track();
        int index = request.index();
        var target = nearest();
        if (action == Action.PLACE || action == Action.REMOVE || action == Action.REPLACE || action == Action.LEVEL) {
            var actual = installed.resolve(track);
            if (index < 0 || index >= track.size() || request.aim().pick(player, plan.origin(), actual) != index) {
                respond(Note.AIM);
                return;
            }
            target = plan.origin().offset(BlockPos.containing(SiteAim.bounds(actual, index).getCenter())).above();
        }
        SiteParts after;
        try {
            after = switch (action) {
                case PLACE -> installed.has(index) ? installed : installed.set(track, index, track.part(index));
                case REMOVE -> installed.set(track, index, null);
                case REPLACE -> !installed.has(index) || request.part() == null ? installed
                        : installed.set(track, index, request.part());
                case ROAD -> installed.fill(track, Group.ROAD, 0);
                case SCENERY -> installed.fill(track, Group.SCENERY, 0);
                case LEVEL -> installed.fill(track, Group.LEVEL, track.layer(index));
                case ALL -> installed.fill(track, Group.ALL, 0);
                case UNDO -> history.peekLast();
                default -> null;
            };
        } catch (IllegalArgumentException invalid) {
            respond(Note.SUPPORT);
            return;
        }
        if (after == null || after.equals(installed)) {
            respond(Note.UNCHANGED);
            return;
        }
        var shelf = db.shelf();
        var next = after.empty() ? null : seed.withPieces(shelf, after);
        var check = ToySites.edit(player, seed.id(), target, current == null ? null : ToySites.layout(current, shelf),
                next == null ? null : ToySites.layout(next, shelf), installed);
        if (!check.clear()) {
            respond(Note.BLOCKED, 0, check, Map.of());
            return;
        }
        var order = next == null ? current : next;
        var quote = db.quote(order, next == null);
        if (!quote.ready()) {
            var missing = new EnumMap<Part, Integer>(Part.class);
            for (var part : Part.values()) {
                int n = quote.missing().getOrDefault(part.item, 0);
                if (n > 0) missing.put(part, n);
            }
            respond(quote.full() ? Note.FULL : Note.MISSING, 0, Check.CLEAR, missing);
            return;
        }
        if (!db.commit(order, next == null)) {
            respond(Note.UNCHANGED);
            return;
        }
        int change = after.pieces().size() - installed.pieces().size();
        if (action == Action.UNDO) history.removeLast();
        else {
            if (history.size() == HISTORY) history.removeFirst();
            history.addLast(installed);
        }
        current = next;
        installed = after;
        ToySites.changed(player, db.state(), seed.id());
        respond(action == Action.UNDO ? Note.UNDONE : change < 0 ? Note.REMOVED : change == 0 ? Note.CHANGED : Note.PLACED,
                Math.abs(change), Check.CLEAR, Map.of());
    }

    private void respond(Note note) { respond(note, 0, Check.CLEAR, Map.of()); }

    private void respond(Note note, int amount, Check check, Map<Part, Integer> missing) {
        token = UUID.randomUUID();
        expires = level.getServer().getTickCount() + 12000;
        PacketDistributor.sendToPlayer(player, new SiteEdit(token, seed.id(), source.title(), plan, installed,
                !history.isEmpty(), note, amount, check, missing));
    }
}
