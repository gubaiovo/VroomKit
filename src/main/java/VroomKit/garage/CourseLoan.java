package VroomKit.garage;

import VroomKit.challenge.CourseBook;
import VroomKit.challenge.TrialStatus;
import VroomKit.control.DrivingRange;
import VroomKit.motion.Chassis.State;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.network.PacketDistributor;

/** One temporary driver and display. No garage entry, vehicle key, transferable stack or material bill. */
final class CourseLoan implements DrivePermit {
    final CourseSite site;
    final CourseJournal journal;
    private final ItemStack controller;
    private final int slot;
    private boolean driving;
    private TrialStatus sent;
    private int attempt = 1;
    TrialProgress progress;

    CourseLoan(ServerPlayer owner, CourseSite site) {
        this.site = site;
        journal = CourseJournal.begin(owner, site);
        controller = owner.getMainHandItem();
        slot = owner.getInventory().getSelectedSlot();
        progress = new TrialProgress(site, journal.entitlement());
        trace("start", journal.entitlement());
    }

    @Override public String code() { return site.stage().code(); }
    @Override public DrivingRange range() { return DrivingRange.DEFAULT; }
    @Override public boolean deployed() { return driving; }

    @Override public boolean held(ServerPlayer owner) {
        return (!journal.current().rewarding() || owner.gameMode.getGameModeForPlayer() == GameType.SURVIVAL)
                && owner.getInventory().getSelectedSlot() == slot && owner.getMainHandItem() == controller
                && controller.getItem() instanceof GuideBook && owner.containerMenu == owner.inventoryMenu;
    }

    @Override public boolean launch(ServerPlayer owner, DrivingSurface surface, CarDisplay display, State state) {
        driving = display.appearance.equals(site.car()) && site.launch().equals(state)
                && site.inspect(owner, display, null).clear() && surface.safe(owner, state, display);
        if (!driving) owner.sendOverlayMessage(text("closed"));
        return driving;
    }

    @Override public boolean retire() {
        driving = false;
        return false;
    }

    void clearSite(ServerPlayer player, CourseBook.End reason) {
        try {
            journal.withdraw(player, reason);
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
        }
    }

    void show(ServerPlayer owner) {
        PacketDistributor.sendToPlayer(owner, new CourseBook.Site(site.origin(), site.turns(), journal.current().rewarding(), site.stage()));
        sync(owner);
    }

    void restart() {
        trace("retry", "K");
        attempt++;
        progress = progress.retry(site);
        trace("start", progress.status().alignment());
    }

    /** No world, identity, inventory contents or absolute coordinates in play-test logs. */
    void trace(String event, Object result) {
        if (Boolean.getBoolean("vroomkit.traceTrial")) {
            com.mojang.logging.LogUtils.getLogger().info("[VroomKit trial] {} attempt={} {}={} gates={}",
                    code(), attempt, event, result, progress.status().passed());
        }
    }

    void sync(ServerPlayer owner) {
        var next = progress.status();
        if (next.equals(sent)) return;
        if (next.discovered() && (sent == null || !sent.discovered())) trace("found", next.finding());
        sent = next;
        PacketDistributor.sendToPlayer(owner, next);
    }

    static void clear(ServerPlayer owner) {
        PacketDistributor.sendToPlayer(owner, new CourseBook.Site(null, 0));
    }

    static Component text(String key) {
        return Component.translatable("vroomkit.course." + key);
    }
}
