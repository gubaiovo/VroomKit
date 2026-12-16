package VroomKit.garage;

import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.CourseBook.Problem;
import VroomKit.challenge.Footprint;
import VroomKit.challenge.SiteParts;
import VroomKit.challenge.Span;
import VroomKit.challenge.ToyLayout;
import VroomKit.challenge.ToyLayout.Update;
import VroomKit.garage.Projects.Build;
import VroomKit.motion.Chassis.State;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

/** Derived from the durable placement list. Never requests a chunk ticket or restores a block snapshot. */
final class ToySites {
    private static final Map<MinecraftServer, ToySites> LOADED = new IdentityHashMap<>();

    private static final class Site {
        final UUID id;
        final ToyLayout layout;
        final List<BlockPos> supports;
        final List<BlockPos> cells;
        final List<AABB> deck;
        final StopLight light = new StopLight();
        private boolean visible, lit;
        private int passed;

        Site(UUID id, ToyLayout layout) {
            this.id = id;
            this.layout = layout;
            supports = layout.supports();
            cells = layout.clearance();
            deck = layout.deck();
        }

        Check inspect(ServerPlayer player, boolean placing, BlockPos target, Set<BlockPos> additions) {
            var level = player.level();
            if (layout.end() != null) {
                var issue = layout.span().problem();
                if (issue != Span.Problem.NONE) {
                    return new Check(issue == Span.Problem.LENGTH ? Problem.LENGTH : Problem.SLOPE, layout.end());
                }
            }
            if (placing && (target != null ? !player.isWithinBlockInteractionRange(target.below(), 0)
                    : supports.stream().noneMatch(p -> player.isWithinBlockInteractionRange(p.below(), 0)))) {
                return new Check(Problem.REACH, target != null ? target : layout.origin());
            }
            for (var cell : cells) {
                var issue = access(player, cell, placing);
                if (!issue.clear()) return issue;
                var state = level.getBlockState(cell);
                if (!state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) {
                    return SiteSpace.obstacle(level, cell, Problem.OCCUPIED);
                }
                if (placing && (additions == null || additions.contains(cell))) {
                    var occupants = level.getEntities((Entity) null, new AABB(cell), e -> !e.isSpectator());
                    if (!occupants.isEmpty()) return SiteSpace.occupant(player,
                            occupants.contains(player) ? player : occupants.getFirst());
                }
            }
            for (var pin : supports) {
                var at = pin.below();
                var support = level.getBlockState(at);
                if (support.hasBlockEntity() || !support.getFluidState().isEmpty()
                        || !support.isFaceSturdy(level, at, Direction.UP)) return SiteSpace.obstacle(level, at, Problem.GROUND);
            }
            return Check.CLEAR;
        }

        void refresh(ServerPlayer player) {
            var issue = inspect(player, false, null, null);
            if (issue.clear() == visible) return;
            visible = issue.clear();
            passed = 0;
            lit = light.update(false);
            sync(player);
            if (!visible && issue.problem() != Problem.UNLOADED) player.sendSystemMessage(reason(issue));
        }

        void sync(ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new Update(id, visible ? layout : null, passed, lit));
        }

        void progress(ServerPlayer player, State car) {
            if (!visible || layout.end() != null) return;
            if (layout.track() != null) {
                boolean next = light.update(car != null && layout.present(layout.track().tiles().size() - 1)
                        && StopLight.contains(layout.tray(), car));
                if (lit != next) {
                    lit = next;
                    sync(player);
                }
                return;
            }
            if (car == null) {
                light.update(false);
                if (passed != 0) {
                    passed = 0;
                    lit = light.update(false);
                    sync(player);
                }
                return;
            }
            if (passed >= supports.size()) return;
            var pin = supports.get(passed);
            boolean inside = Math.hypot(car.x() - pin.getX() - .5, car.z() - pin.getZ() - .5) <= .48
                    && Math.abs(car.y() - pin.getY()) < .25 && car.grounded();
            if (passed + 1 == supports.size() && layout.pins().stop()) {
                inside = light.update(inside && Math.abs(car.speed()) < .01);
            }
            if (inside) {
                lit = ++passed == supports.size();
                sync(player);
                player.sendOverlayMessage(Component.translatable("vroomkit.works.progress", passed, supports.size()));
            }
        }
    }

    private final ServerLevel level;
    private final List<Site> sites = new ArrayList<>();
    private final Map<BlockPos, UUID> reserved = new HashMap<>();
    private final ServerPlayer player;

    private ToySites(ServerPlayer player, Projects projects) {
        this.player = player;
        level = player.level();
        for (var build : projects.builds()) {
            if (level.dimension().identifier().toString().equals(build.dimension())) add(build, projects.shelf());
        }
    }

    private Site add(Build build, WorkShelf shelf) {
        var site = new Site(build.id(), layout(build, shelf));
        sites.add(site);
        if (site.layout.pins() == null) for (var cell : site.cells) reserved.put(cell, site.id);
        return site;
    }

    static ToyLayout layout(Build build, WorkShelf shelf) {
        if (build.end() != null) return ToyLayout.bridge(build.span());
        var plan = ToyLayout.at(build.anchor().pos(), build.rotated(shelf));
        return build.fitted() == null ? plan : new ToyLayout(plan.origin(), plan.track(), null, null, build.fitted());
    }

    static Component reason(Check issue) {
        return Component.translatable("vroomkit.course." + issue.problem().name().toLowerCase(Locale.ROOT),
                issue.pos().toShortString());
    }

    static Check inspect(ServerPlayer player, ToyLayout layout) {
        return inspect(player, layout, null);
    }

    static Check inspect(ServerPlayer player, ToyLayout layout, UUID moving) {
        return inspect(player, layout, moving, null);
    }

    private static Check access(ServerPlayer player, BlockPos cell, boolean placing) {
        var level = player.level();
        if (!level.isInWorldBounds(cell) || !level.isInWorldBounds(cell.below())) return new Check(Problem.HEIGHT, cell);
        if (level.getChunkSource().getChunkNow(cell.getX() >> 4, cell.getZ() >> 4) == null
                || !level.isPositionEntityTicking(cell)) return new Check(Problem.UNLOADED, cell);
        if (!level.getWorldBorder().isWithinBounds(cell) || placing && (!player.mayBuild()
                || !player.mayInteract(level, cell) || !player.mayInteract(level, cell.below()))) {
            return new Check(Problem.PROTECTED, cell);
        }
        return Check.CLEAR;
    }

    static Check edit(ServerPlayer player, UUID id, BlockPos target, ToyLayout old, ToyLayout next, SiteParts before) {
        if (!player.isWithinBlockInteractionRange(target.below(), 0)) return new Check(Problem.REACH, target);
        if (old != null) for (var cell : old.clearance()) {
            var issue = access(player, cell, true);
            if (!issue.clear()) return issue;
        }
        return next == null ? Check.CLEAR : inspect(player, next, id, target, Set.copyOf(next.additions(before)));
    }

    static Check inspect(ServerPlayer player, ToyLayout layout, UUID moving, BlockPos target) {
        return inspect(player, layout, moving, target, null);
    }

    private static Check inspect(ServerPlayer player, ToyLayout layout, UUID moving, BlockPos target,
                                 Set<BlockPos> additions) {
        var site = new Site(Update.CLEAR, layout);
        var result = site.inspect(player, true, target, additions);
        if (additions == null && target != null && layout.track() != null) {
            result = SiteSpace.advise(result, player, target, layout.origin(), Footprint.of(layout.track()));
        }
        if (!result.clear()) return result;
        if (layout.pins() == null) {
            var state = LOADED.get(player.level().getServer());
            if (state == null || state.level != player.level()) return result;
            for (var cell : site.cells) {
                var owner = state.reserved.get(cell);
                if (owner != null && !owner.equals(moving)) return new Check(Problem.OVERLAP, cell);
            }
        }
        return result;
    }

    static UUID find(ServerPlayer player, BlockPos pos) {
        var state = LOADED.get(player.level().getServer());
        if (state == null || state.player != player || state.level != player.level()) return null;
        for (var site : state.sites) if (site.supports.contains(pos)) return site.id;
        return null;
    }

    static boolean reserved(ServerLevel level, BlockPos pos) {
        var state = LOADED.get(level.getServer());
        return state != null && state.level == level && state.reserved.containsKey(pos);
    }

    static void reload(ServerPlayer player, Projects projects) {
        var current = new ToySites(player, projects);
        LOADED.put(player.level().getServer(), current);
        PacketDistributor.sendToPlayer(player, new Update(Update.CLEAR, null, 0, false));
        for (var site : current.sites) site.refresh(player);
    }

    /** One edit must not clear unrelated sites, their lights, or their progress. */
    static void changed(ServerPlayer player, Projects projects, UUID id) {
        var state = LOADED.get(player.level().getServer());
        if (state == null || state.player != player || state.level != player.level()) {
            reload(player, projects);
            return;
        }
        var previous = state.sites.stream().filter(site -> site.id.equals(id)).findFirst().orElse(null);
        if (previous != null) {
            state.sites.remove(previous);
            for (var cell : previous.cells) state.reserved.remove(cell, id);
        }
        for (var build : projects.builds()) {
            if (!build.id().equals(id) || !state.level.dimension().identifier().toString().equals(build.dimension())) continue;
            var next = state.add(build, projects.shelf());
            next.refresh(player);
            if (next.visible) return;
            break;
        }
        if (previous != null && previous.visible) {
            PacketDistributor.sendToPlayer(player, new Update(id, null, 0, false));
        }
    }

    static void load(ServerPlayer player) {
        if (!DriveServer.allowed(player)) return;
        try {
            reload(player, new ProjectStore(player).state());
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
        }
    }

    static void stop(MinecraftServer server) { LOADED.remove(server); }

    static void tick(MinecraftServer server, DriveSession session) {
        var state = LOADED.get(server);
        if (state == null) return;
        if (server.isPublished() || state.player.hasDisconnected() || state.player.level() != state.level) {
            stop(server);
            if (!state.player.hasDisconnected()) {
                PacketDistributor.sendToPlayer(state.player, new Update(Update.CLEAR, null, 0, false));
            }
            return;
        }
        var car = session == null ? null : session.personalCar();
        for (var site : state.sites) {
            if (server.getTickCount() % 10 == 0) site.refresh(state.player);
            site.progress(state.player, car);
        }
    }

    static void nearby(ServerLevel level, AABB query, List<AABB> out) {
        var state = LOADED.get(level.getServer());
        if (state == null || state.level != level) return;
        for (var site : state.sites) {
            if (!site.visible) continue;
            for (var box : site.deck) if (box.intersects(query)) out.add(box);
        }
    }

    static double top(ServerLevel level, BlockPos floor, double y) {
        var boxes = new ArrayList<AABB>();
        double x = floor.getX() + .5, z = floor.getZ() + .5;
        nearby(level, new AABB(x - .01, y - .01, z - .01, x + .01, y + .1, z + .01), boxes);
        for (var box : boxes) y = Math.max(y, box.maxY);
        return y;
    }
}
