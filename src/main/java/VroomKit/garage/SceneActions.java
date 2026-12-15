package VroomKit.garage;

import VroomKit.garage.ScenePiece.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** One single-player garage, one outstanding choice. Never restore a rectangular world snapshot. */
final class SceneActions {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private Ticket pending;

    enum Status { HERE, DIFFERENT, UNLOADED, PROTECTED, OTHER_WORLD }
    record Ticket(UUID token, Garage.Key key, Vehicle car, String dimension, BlockPos target, Direction facing,
                  List<ScenePiece> pieces, List<Status> states, boolean confirm) {}

    static Component text(String key, Object... args) {
        return Component.translatable("vroomkit.scene." + key, args);
    }

    static String key(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    void open(ServerPlayer player, Garage garage, Vehicle.Id expected, BlockPos support) {
        pending = null;
        if (!DriveServer.allowed(player) || DriveServer.busy(player)) {
            player.sendSystemMessage(DriveServer.busyMessage(player));
            return;
        }
        var held = CarKit.read(player.getMainHandItem());
        if (held == null || expected != null && !expected.equals(held.id())) {
            player.sendSystemMessage(text("hold"));
            return;
        }
        var car = garage.resolveKey(player.getUUID(), held);
        if (car.state() != Vehicle.State.BOXED) throw new IllegalArgumentException("Pack first");
        var pieces = garage.parts(car.id());
        var target = support == null ? null : support.above().immutable();
        present(player, garage, new Ticket(UUID.randomUUID(), held, car, dimension(player.level()), target,
                player.getDirection(), pieces, inspect(player, pieces), false));
    }

    private void present(ServerPlayer player, Garage garage, Ticket ticket) {
        pending = ticket;
        new GarageDialogs(player, garage, false).scene(ticket);
    }

    void choose(ServerPlayer player, Garage garage, String token, String choice) {
        var ticket = pending;
        if (ticket == null || !ticket.token().toString().equals(token)) {
            player.sendSystemMessage(text("stale"));
            return;
        }
        pending = null;
        if (!DriveServer.allowed(player) || DriveServer.busy(player)
                || !ticket.dimension().equals(dimension(player.level()))
                || !ticket.key().equals(CarKit.read(player.getMainHandItem()))
                || garage.resolveKey(player.getUUID(), ticket.key()) != ticket.car()
                || !garage.parts(ticket.key().id()).equals(ticket.pieces())) {
            player.sendSystemMessage(text("stale"));
            return;
        }
        if ("review".equals(choice) && !ticket.confirm() && !ticket.pieces().isEmpty()) {
            present(player, garage, new Ticket(UUID.randomUUID(), ticket.key(), ticket.car(), ticket.dimension(),
                    null, ticket.facing(), ticket.pieces(), inspect(player, ticket.pieces()), true));
            return;
        }
        if (ticket.confirm()) {
            if (!"confirm".equals(choice) || ticket.pieces().isEmpty()) throw new IllegalArgumentException("Bad confirmation");
            apply(player, garage, ticket, ticket.pieces(), null);
            return;
        }
        boolean remove = choice.startsWith("take_");
        var kind = Kind.valueOf((remove ? choice.substring(5) : choice).toUpperCase(Locale.ROOT));
        var old = ticket.pieces().stream().filter(p -> p.kind() == kind).toList();
        if (remove) {
            if (old.isEmpty()) throw new IllegalArgumentException("No such piece");
            apply(player, garage, ticket, old, null);
        } else if (ticket.target() != null) {
            var facing = kind == Kind.CASE ? ticket.facing().getOpposite() : ticket.facing();
            var part = new ScenePiece(ticket.key().id(), kind, ticket.dimension(), ticket.target(), facing, UUID.randomUUID());
            apply(player, garage, ticket, old, part);
        }
    }

    private static String dimension(ServerLevel level) {
        return level.dimension().identifier().toString();
    }

    private static boolean ready(ServerLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos) || !level.isInWorldBounds(pos.below())) return false;
        for (int x = (pos.getX() - 1) >> 4; x <= (pos.getX() + 1) >> 4; x++) {
            for (int z = (pos.getZ() - 1) >> 4; z <= (pos.getZ() + 1) >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return level.isPositionEntityTicking(pos);
    }

    private static boolean canEdit(ServerPlayer player, BlockPos pos) {
        return player.mayBuild() && player.mayInteract(player.level(), pos)
                && player.mayInteract(player.level(), pos.below())
                && player.level().getWorldBorder().isWithinBounds(pos);
    }

    private static List<Status> inspect(ServerPlayer player, List<ScenePiece> pieces) {
        return pieces.stream().map(part -> status(player, part)).toList();
    }

    private static Status status(ServerPlayer player, ScenePiece part) {
        var level = player.level();
        if (!dimension(level).equals(part.dimension())) return Status.OTHER_WORLD;
        if (!ready(level, part.pos())) return Status.UNLOADED;
        if (!canEdit(player, part.pos())) return Status.PROTECTED;
        return matches(level, part) ? Status.HERE : Status.DIFFERENT;
    }

    private static boolean matches(ServerLevel level, ScenePiece part) {
        return level.getBlockEntity(part.pos()) instanceof SceneMarker marker && marker.matches(part);
    }

    private static String problem(ServerPlayer player, Garage garage, ScenePiece part) {
        var level = player.level();
        var pos = part.pos();
        if (!ready(level, pos)) return "unloaded";
        if (!player.isWithinBlockInteractionRange(pos.below(), 0)) return "reach";
        if (!canEdit(player, pos)) return "protected";
        if (!SceneBlock.attached(part).canSurvive(level, pos)) return "support";
        if (ToySites.reserved(level, pos) || garage.reserved(part.dimension(), pos)
                || level.getBlockState(pos) != Blocks.AIR.defaultBlockState()
                || level.getBlockEntity(pos) != null
                || !level.getEntities((Entity) null, new AABB(pos).deflate(1e-6), e -> !e.isSpectator()).isEmpty()) {
            return "occupied";
        }
        return null;
    }

    private static void apply(ServerPlayer player, Garage garage, Ticket ticket,
                              List<ScenePiece> remove, ScenePiece fresh) {
        var level = player.level();
        var previous = new ArrayList<ScenePiece>();
        for (var part : remove) {
            var status = status(player, part);
            if (status != ticket.states().get(ticket.pieces().indexOf(part))) {
                player.sendSystemMessage(text("changed", part.pos().toShortString()));
                return;
            }
            if (status == Status.HERE) previous.add(part);
            else if (status != Status.DIFFERENT || !ticket.confirm()) {
                player.sendSystemMessage(text(key(status), part.pos().toShortString(), part.dimension()));
                return;
            }
        }
        if (fresh != null) {
            var reason = problem(player, garage, fresh);
            if (reason != null) {
                player.sendSystemMessage(text(reason, fresh.pos().toShortString()));
                return;
            }
            if (!place(level, fresh)) {
                player.sendSystemMessage(text("changed", fresh.pos().toShortString()));
                return;
            }
        }
        // Stage a move before retiring the old piece. Roll back only our exact seals, and only into air.
        var removed = new ArrayList<ScenePiece>();
        for (var part : previous) {
            if (!erase(level, part)) {
                if (fresh != null) erase(level, fresh);
                for (var old : removed) {
                    if (place(level, old) && level.getBlockEntity(old.pos()) instanceof SceneMarker marker) marker.refresh();
                }
                player.sendSystemMessage(text("changed", part.pos().toShortString()));
                return;
            }
            removed.add(part);
        }
        var next = new ArrayList<>(ticket.pieces());
        next.removeAll(remove);
        if (fresh != null) next.add(fresh);
        garage.setParts(player.getUUID(), ticket.key(), ticket.pieces(), next);
        if (fresh != null && level.getBlockEntity(fresh.pos()) instanceof SceneMarker marker) {
            marker.refresh();
            player.sendOverlayMessage(text("placed", text(key(fresh.kind())), fresh.pos().toShortString()));
        } else {
            player.sendSystemMessage(text("collected", ticket.car().id().shortCode(), removed.size(),
                    remove.size() - removed.size()));
        }
    }

    private static boolean place(ServerLevel level, ScenePiece part) {
        var pos = part.pos();
        var state = SceneBlock.attached(part);
        if (level.getBlockState(pos) != Blocks.AIR.defaultBlockState() || !state.canSurvive(level, pos)
                || !level.setBlock(pos, state, FLAGS)) return false;
        if (level.getBlockState(pos) != state) return false;
        if (level.getBlockEntity(pos) instanceof SceneMarker marker) {
            marker.bind(part);
            return true;
        }
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
        return false;
    }

    private static boolean erase(ServerLevel level, ScenePiece part) {
        return matches(level, part) && level.setBlock(part.pos(), Blocks.AIR.defaultBlockState(), FLAGS);
    }
}
