package VroomKit.garage;

import VroomKit.garage.Projects.Build;
import VroomKit.garage.Projects.Order;
import VroomKit.workshop.Materials;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;

/** Moving a kit, building a road and taking it back share the same receipt protocol as rewards. */
final class ProjectStore {
    private static final String RECEIPT = "vroomkit_construction";
    private final ServerPlayer player;
    private final WorldFile<Projects> file;
    private Projects saved;

    record Quote(Map<String, Integer> missing, boolean full, InventoryCommit batch) {
        boolean ready() { return missing.isEmpty() && !full; }
    }

    ProjectStore(ServerPlayer player) {
        this.player = player;
        var root = WorldFile.folder(player.level().getServer());
        file = new WorldFile<>(root.resolve("builds-" + player.getUUID() + ".vk"), Projects.class);
        saved = file.read();
        if (!shelf().owner().equals(player.getUUID())) throw new WorldFile.Fault("Wrong project owner");
        if (saved != null && saved.pending() != null) complete();
        if (!state().receipt().equals(receipt())) throw new WorldFile.Fault("Player and construction data disagree");
    }

    private String receipt() { return InventoryCommit.receipt(player, RECEIPT); }
    Projects state() { return saved == null ? Projects.empty(player.getUUID()) : saved; }
    WorkShelf shelf() { return state().shelf(); }

    private void write(Projects next) {
        file.put(saved, next);
        saved = next;
    }

    void save(WorkShelf next) {
        if (!shelf().equals(next)) write(state().save(next));
    }

    private ItemStack sample(Build build, String name) {
        if (name.startsWith("planks@")) {
            var wood = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(name.substring(7))));
            if (!wood.is(ItemTags.PLANKS)) throw new WorldFile.Fault("Plank type unavailable");
            return wood;
        }
        return Projects.KIT.equals(name) ? CarKit.boxed(build.replica(shelf())) : Materials.stack(name);
    }

    /** Record the selected wood species so recovery cannot debit a different stack. */
    private int takePlanks(InventoryCommit.Plan plan, int amount) {
        int taken = 0;
        for (var stack : player.getInventory().getNonEquipmentItems()) {
            if (!stack.is(ItemTags.PLANKS)) continue;
            var sample = new ItemStack(stack.getItem());
            if (!ItemStack.isSameItemSameComponents(stack, sample)) continue;
            taken += plan.take("planks@" + BuiltInRegistries.ITEM.getKey(stack.getItem()), sample, amount - taken);
            if (taken == amount) break;
        }
        return taken;
    }

    Quote quote(Build build, boolean removing) {
        return quote(shelf(), build, state().charge(build, removing));
    }

    Quote quote(WorkShelf source, Build build, boolean removing) {
        return quote(source, build, build.bill(source, removing));
    }

    private Quote quote(WorkShelf source, Build build, Map<String, Integer> costs) {
        var plan = new InventoryCommit.Plan(player);
        var items = new TreeMap<>(costs);
        var missing = new LinkedHashMap<String, Integer>();
        for (var line : items.entrySet()) {
            String name = line.getKey();
            int amount = line.getValue();
            if (amount <= 0) continue;
            int taken = name.equals("planks") ? takePlanks(plan, amount) : plan.take(name, Materials.stack(name), amount);
            if (taken < amount) missing.put(name, amount - taken);
        }
        if (!missing.isEmpty()) return new Quote(Map.copyOf(missing), false, null);
        for (var line : items.entrySet()) {
            String name = line.getKey();
            int amount = -line.getValue();
            if (amount <= 0) continue;
            var stack = Projects.KIT.equals(name) ? CarKit.boxed(build.replica(source)) : Materials.stack(name);
            if (plan.add(name, stack, amount) != amount) return new Quote(Map.of(), true, null);
        }
        return new Quote(Map.of(), false, plan.batch());
    }

    void relocate(Build old, VroomKit.challenge.Span target) {
        write(state().relocate(old, target));
    }

    /** Caller has just checked the one-time ticket, dimension, reach, occupancy and ownership. */
    boolean commit(Build build, boolean removing) {
        if (!Pages.ready(player)) return false;
        var quote = quote(build, removing);
        if (!quote.ready()) return false;
        var order = new Order(build, removing, quote.batch());
        var prepared = state().prepare(order);
        if (quote.batch() != null) InventoryCommit.checkpoint(player);
        write(prepared);
        complete();
        return true;
    }

    private void complete() {
        var order = saved.pending();
        var build = order.build();
        if (order.batch() != null) {
            order.batch().apply(player, RECEIPT, saved.receipt(), item -> sample(build, item), () -> {
                if (build.car() != null) GarageData.receive(player.level().getServer(), build.replica(shelf()));
            });
        }
        write(saved.finish(receipt()));
        player.inventoryMenu.broadcastChanges();
    }
}
