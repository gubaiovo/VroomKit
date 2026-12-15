package VroomKit.garage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

/**
 * A receipt is saved in the same player NBT as the changed slots. Only the server thread can
 * enter this method. Nothing is broadcast until the receipt has been read back from disk.
 */
record InventoryCommit(UUID id, List<Slot> slots) {
    record Slot(int index, String item, int before, int after) {
        Slot {
            if (index < 0 || index >= 36 || item.isBlank() || before == after
                    || before < 0 || before > 64 || after < 0 || after > 64) {
                throw new IllegalArgumentException("Invalid inventory change");
            }
        }
    }

    InventoryCommit {
        slots = List.copyOf(slots);
        if (id == null || slots.isEmpty() || slots.size() > 36) throw new IllegalArgumentException("Empty change");
        var seen = new HashSet<Integer>();
        for (var slot : slots) if (!seen.add(slot.index())) throw new IllegalArgumentException("Repeated slot");
    }

    private static CompoundTag data(ServerPlayer player) {
        var root = player.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG)) root.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return root.getCompound(Player.PERSISTED_NBT_TAG).orElseThrow(() -> new WorldFile.Fault("Invalid receipt data"));
    }

    static String receipt(ServerPlayer player, String key) {
        var tag = data(player);
        if (!tag.contains(key)) return "";
        return tag.getString(key).orElseThrow(() -> new WorldFile.Fault("Unreadable receipt"));
    }

    // Inventory.save may be newer than the world autosave, or older. Pin the pre-image first.
    static void checkpoint(ServerPlayer player) {
        var server = player.level().getServer();
        if (player.hasDisconnected() || !server.isSameThread()
                || server.getPlayerList().getPlayer(player.getUUID()) != player) {
            throw new WorldFile.Fault("Player cannot checkpoint");
        }
        var stamp = UUID.randomUUID().toString();
        data(player).putString("vroomkit_checkpoint", stamp);
        server.getPlayerList().saveAll();
        var disk = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat");
        try {
            var saved = NbtIo.readCompressed(disk, NbtAccounter.defaultQuota())
                    .getCompoundOrEmpty("NeoForgeData").getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
            if (!stamp.equals(saved.getStringOr("vroomkit_checkpoint", ""))) {
                throw new WorldFile.Fault("Player checkpoint was not committed");
            }
        } catch (IOException ex) {
            throw new WorldFile.Fault("Player checkpoint could not be verified", ex);
        }
    }

    boolean isCommitted(String previous, String current) {
        if (id.toString().equals(current)) return true;
        if (previous.equals(current)) return false;
        throw new WorldFile.Fault("Receipt conflict for batch " + id);
    }

    void apply(ServerPlayer player, String key, String previous, Function<String, ItemStack> template,
               Runnable beforeCommit) {
        var inventory = player.getInventory();
        boolean paid = isCommitted(previous, receipt(player, key));
        var copies = new ArrayList<ItemStack>();
        for (var change : slots) {
            var sample = template.apply(change.item());
            int count = paid ? change.after() : change.before();
            var current = inventory.getItem(change.index());
            if (sample.isEmpty() || Math.max(change.before(), change.after()) > sample.getMaxStackSize()
                    || current.getCount() != count || count > 0 && !ItemStack.isSameItemSameComponents(current, sample)) {
                throw new WorldFile.Fault("Inventory conflict in slot " + change.index() + " for batch " + id);
            }
            copies.add(change.after() == 0 ? ItemStack.EMPTY : sample.copyWithCount(change.after()));
        }
        beforeCommit.run();
        if (!paid) {
            for (int i = 0; i < slots.size(); i++) inventory.setItem(slots.get(i).index(), copies.get(i));
            data(player).putString(key, id.toString());
            inventory.setChanged();
        }
        checkpoint(player);
    }

    static final class Plan {
        private final List<ItemStack> items;
        private final List<Slot> changes = new ArrayList<>();
        private final boolean[] changed = new boolean[36];

        Plan(ServerPlayer player) {
            items = player.getInventory().getNonEquipmentItems();
        }

        int add(String item, ItemStack sample, int amount) {
            if (sample.isEmpty()) throw new WorldFile.Fault("Missing reward item " + item);
            int left = amount;
            for (int pass = 0; pass < 2 && left > 0; pass++) {
                for (int i = 0; i < items.size() && left > 0; i++) {
                    var stack = items.get(i);
                    if (changed[i] || stack.isEmpty() != (pass == 1)) continue;
                    if (!stack.isEmpty() && !ItemStack.isSameItemSameComponents(stack, sample)) continue;
                    int give = Math.min(left, sample.getMaxStackSize() - stack.getCount());
                    if (give <= 0) continue;
                    changes.add(new Slot(i, item, stack.getCount(), stack.getCount() + give));
                    changed[i] = true;
                    left -= give;
                }
            }
            return amount - left;
        }

        InventoryCommit batch() { return changes.isEmpty() ? null : new InventoryCommit(UUID.randomUUID(), changes); }
    }
}
