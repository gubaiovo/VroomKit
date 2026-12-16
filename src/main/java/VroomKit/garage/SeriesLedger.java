package VroomKit.garage;

import VroomKit.challenge.Starbridge;
import VroomKit.workshop.Materials;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Only the private world's server thread may reserve, draw and transfer a box. */
final class SeriesLedger {
    private static final String RECEIPT = "vroomkit_starbridge_v1";
    private final ServerPlayer player;
    private final WorldFile<Album> file;
    private final Inbox inbox;
    private Album saved;

    SeriesLedger(ServerPlayer player) {
        this.player = player;
        var path = WorldFile.folder(player.level().getServer()).resolve("starbridge-v1-" + player.getUUID() + ".vk");
        file = new WorldFile<>(path, Album.class);
        saved = file.read();
        if (saved != null && !saved.owner().equals(player.getUUID())) throw new WorldFile.Fault("Wrong album owner");
        inbox = new Inbox(player);
        if (saved != null && saved.hold() != null) complete();
        if (!album().receipt().equals(receipt())) throw new WorldFile.Fault("Series and player save disagree");
    }

    private String receipt() { return InventoryCommit.receipt(player, RECEIPT); }

    Inbox.Account account() { return inbox.account(); }

    Album album() { return saved == null ? Album.empty(player.getUUID()) : saved; }

    private void write(Album next) {
        file.put(saved, next);
        saved = next;
    }

    boolean sealed(UUID id) { return inbox.account().issued(id) && !album().used(id); }

    InventoryCommit prepare(UUID box, UUID operation) {
        var inventory = player.getInventory();
        if (!sealed(box) || !ItemStack.matches(player.getMainHandItem(), SeriesCase.sealed(box))) return null;
        var key = Materials.stack(Starbridge.KEY);
        for (int i = 0; i < inventory.getNonEquipmentItems().size(); i++) {
            var stack = inventory.getItem(i);
            if (ItemStack.isSameItemSameComponents(key, stack)) {
                return new InventoryCommit(operation, List.of(
                        new InventoryCommit.Slot(inventory.getSelectedSlot(), Parcel.CASE, 1, 0),
                        new InventoryCommit.Slot(i, Starbridge.KEY, stack.getCount(), stack.getCount() - 1)));
            }
        }
        return null;
    }

    private void reserve(UUID box, InventoryCommit batch) {
        InventoryCommit.checkpoint(player);
        write(album().reserve(box, batch));
    }

    private void decide() {
        int index = player.getRandom().nextInt(saved.available().size());
        write(saved.decide(index));
    }

    Album.Draw open(UUID box, InventoryCommit expected, String previous) {
        var prior = album().previous(expected.id());
        if (prior != null) return prior.box().equals(box) ? prior : null;
        if (!Pages.ready(player) || !Starbridge.available() || !previous.equals(album().receipt())
                || !expected.equals(prepare(box, expected.id()))) return null;
        reserve(box, expected);
        decide();
        complete();
        return saved.draws().getLast();
    }

    private void debit() {
        var hold = saved.hold();
        if (!saved.decided() || !inbox.account().issued(hold.box())) throw new WorldFile.Fault("Unknown reserved box");
        hold.debit().apply(player, RECEIPT, saved.receipt(), item -> item.equals(Parcel.CASE)
                ? SeriesCase.sealed(hold.box()) : Materials.stack(Starbridge.KEY), () -> {});
    }

    private void complete() {
        if (!saved.decided()) {
            write(saved.release(receipt()));
            return;
        }
        debit();
        var posted = inbox.grant(Parcel.series(player.getUUID(), saved.draws().getLast()));
        // Claiming can reuse the empty box slot. Finish the debit before giving that slot a new purpose.
        write(saved.release(receipt()));
        player.inventoryMenu.broadcastChanges();
        var claimed = inbox.claim(inbox.account().revision(), posted.id(), -1, Integer.MAX_VALUE);
        int left = (claimed == null ? posted : claimed).remaining();
        if (left > 0) player.sendSystemMessage(RewardPage.text("left", left));
    }
}
