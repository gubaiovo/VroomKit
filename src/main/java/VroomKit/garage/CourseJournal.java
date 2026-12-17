package VroomKit.garage;

import VroomKit.Handbook;
import VroomKit.challenge.CourseBook.End;
import VroomKit.challenge.Discovery;
import VroomKit.challenge.TrialStatus;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Local hosts have at most one site. An interrupted confirmation takes priority over a new start. */
final class CourseJournal {
    private final WorldFile<CourseRun> file;
    private CourseRun run;
    // Display hint for this loan only. Settlement still reads the persisted receipts.
    private TrialStatus.Finding entitlement = TrialStatus.Finding.PRACTICE;

    CourseJournal(WorldFile<CourseRun> file) {
        this.file = file;
        run = file.read();
    }

    private static CourseJournal open(MinecraftServer server) {
        return new CourseJournal(new WorldFile<>(WorldFile.folder(server).resolve("challenge.vk"), CourseRun.class));
    }

    static CourseRun latest(ServerPlayer player) {
        var run = open(player.level().getServer()).current();
        if (run != null && !run.owner().equals(player.getUUID())) throw new WorldFile.Fault("Unexpected course owner");
        return run;
    }

    static boolean rewarding(ServerPlayer player) {
        return LocalRules.mode(player) == Handbook.Mode.SURVIVAL;
    }

    static CourseJournal begin(ServerPlayer player, CourseSite site) {
        var journal = open(player.level().getServer());
        journal.recover(player);
        boolean pay = rewarding(player);
        if (pay) {
            var account = new Inbox(player).account(); // Resolve any interrupted claim first.
            var prize = Discovery.forStage(site.stage().manifest().id());
            var prior = prize == null ? null : account.discovered(prize);
            journal.entitlement = prior == null ? TrialStatus.Finding.FIRST
                    : prior.remaining() > 0 ? TrialStatus.Finding.WAITING : TrialStatus.Finding.KNOWN;
        }
        journal.prepare(CourseRun.prepare(player.getUUID(), player.level().dimension().identifier().toString(),
                site, pay));
        return journal;
    }

    static void login(ServerPlayer player) {
        if (!DriveServer.allowed(player) || DriveServer.busy(player)) return;
        try {
            ToySites.reload(player, new ProjectStore(player).state());
            new SeriesLedger(player); // Resume a committed debit before another award can reuse its slots.
            var journal = open(player.level().getServer());
            journal.recover(player);
            var waiting = new Inbox(player).account().waitingRuns();
            if (!waiting.isEmpty()) player.sendSystemMessage(RewardPage.text("waiting", waiting.size()));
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
        withdraw(player, End.INTERRUPTED);
        if (run.phase() == CourseRun.Phase.CANCELLED && run.end() != End.PRACTICED) {
            player.sendSystemMessage(Component.translatable("vroomkit.course.cancelled"));
        }
    }

    void withdraw(ServerPlayer player, End reason) {
        write(run.cleared(reason));
        if (run.phase() != CourseRun.Phase.CLEARED || player.hasDisconnected()
                || !DriveServer.allowed(player) || !run.owner().equals(player.getUUID())) return;
        var inbox = new Inbox(player);
        var posted = inbox.grant(Parcel.course(run));
        // Persist both entitlements before retiring the recoverable confirmation. Claim the normal award first.
        var bonus = inbox.account().bonus(run);
        if (bonus != null) inbox.grant(bonus);
        write(run.settled());
        var delivered = inbox.claim(inbox.account().revision(), posted.id(), -1, Integer.MAX_VALUE);
        var result = delivered == null ? posted : delivered;
        player.sendSystemMessage(RewardPage.text("earned", run.manifest().count(),
                RewardPage.text(run.manifest().vehicle().item), run.car().shortCode()));
        if (result.remaining() > 0) player.sendSystemMessage(RewardPage.text("left", result.remaining()));
        if (bonus != null) {
            var gift = inbox.claim(inbox.account().revision(), bonus.id(), -1, 1);
            var name = Component.translatable("item.vroomkit." + run.discovery().ride.id);
            player.sendSystemMessage(RewardPage.text(gift != null && gift.remaining() == 0
                    ? "find_sent" : "find_waiting", name));
        }
    }

    TrialStatus.Finding entitlement() { return entitlement; }

    CourseRun current() { return run; }

    void prepare(CourseRun next) {
        if (run != null && !run.terminal()) throw new WorldFile.Fault("Unresolved course");
        if (next.phase() != CourseRun.Phase.PREPARING) throw new IllegalArgumentException("Not a new course");
        write(next);
    }

    void activate() { write(run.activate()); }

    void confirm(TrialStatus status) { confirm(status, null); }

    void confirm(TrialStatus status, Discovery found) {
        write(run.confirm(status, found));
    }

    void clear() { write(run.cleared()); }

    private void write(CourseRun next) {
        file.put(run, next);
        run = next;
    }
}
