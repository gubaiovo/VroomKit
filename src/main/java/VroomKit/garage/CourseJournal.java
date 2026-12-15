package VroomKit.garage;

import VroomKit.challenge.TrialStatus;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Local hosts have at most one site. An interrupted confirmation takes priority over a new start. */
final class CourseJournal {
    private final WorldFile<CourseRun> file;
    private CourseRun run;

    CourseJournal(WorldFile<CourseRun> file) {
        this.file = file;
        run = file.read();
    }

    private static CourseJournal open(MinecraftServer server) {
        return new CourseJournal(new WorldFile<>(WorldFile.folder(server).resolve("challenge.vk"), CourseRun.class));
    }

    static boolean rewarding(ServerPlayer player) {
        return player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && Files.notExists(WorldFile.folder(player.level().getServer()).resolve("practice"),
                        LinkOption.NOFOLLOW_LINKS);
    }

    static CourseJournal begin(ServerPlayer player, CourseSite site) {
        var journal = open(player.level().getServer());
        journal.recover(player);
        journal.prepare(CourseRun.prepare(player.getUUID(), player.level().dimension().identifier().toString(),
                site, rewarding(player)));
        return journal;
    }

    static void login(ServerPlayer player) {
        if (!DriveServer.allowed(player) || DriveServer.busy(player)) return;
        try {
            open(player.level().getServer()).recover(player);
        } catch (WorldFile.Fault fault) {
            report(player, fault);
        }
    }

    static void report(ServerPlayer player, WorldFile.Fault fault) {
        System.getLogger("vroomkit").log(System.Logger.Level.ERROR, "Challenge journal requires review", fault);
        if (!player.hasDisconnected()) player.sendSystemMessage(CourseLoan.text("review"));
    }

    private void recover(ServerPlayer player) {
        if (run == null || run.terminal()) return;
        if (!run.owner().equals(player.getUUID())) throw new WorldFile.Fault("Unexpected course owner");
        clear();
        if (run.phase() == CourseRun.Phase.CANCELLED) {
            player.sendSystemMessage(Component.translatable("vroomkit.course.cancelled"));
        }
    }

    CourseRun current() { return run; }

    void prepare(CourseRun next) {
        if (run != null && !run.terminal()) throw new WorldFile.Fault("Unresolved course");
        if (next.phase() != CourseRun.Phase.PREPARING) throw new IllegalArgumentException("Not a new course");
        write(next);
    }

    void activate() { write(run.activate()); }

    void confirm(TrialStatus status) {
        if (run.rewarding()) write(run.confirm(status));
    }

    void clear() { write(run.cleared()); }

    private void write(CourseRun next) {
        file.put(run, next);
        run = next;
    }
}
