package VroomKit.workshop;

import VroomKit.VroomKitMod;
import VroomKit.motion.Tires;
import VroomKit.workshop.Workbench.Result;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Prepare all slot changes on copies first, including the space freed by debits. */
public final class Materials {
    private Materials() {}

    public static Map<String, Integer> delta(Shell before, Shell after, Tires oldSet, Tires newSet) {
        var bill = new LinkedHashMap<String, Integer>();
        after.costFrom(before).forEach((key, count) -> bill.put(key.key(), count));
        if (oldSet != newSet) {
            bill.put(newSet.item, 1);
            bill.put(oldSet.item, -1);
        }
        return bill;
    }

    public static ItemStack stack(String part) {
        var key = switch (part) {
            case "planks" -> Identifier.withDefaultNamespace("oak_planks");
            case "iron_ingot", "redstone" -> Identifier.withDefaultNamespace(part);
            default -> Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, part);
        };
        return new ItemStack(BuiltInRegistries.ITEM.getValue(key));
    }

    public static int available(Inventory inventory, String part) {
        var sample = stack(part);
        return inventory.getNonEquipmentItems().stream()
                .filter(s -> ItemStack.isSameItemSameComponents(s, sample)).mapToInt(ItemStack::getCount).sum();
    }

    public static Result exchange(Inventory inventory, Map<String, Integer> bill, boolean commit) {
        var original = inventory.getNonEquipmentItems();
        var slots = new ArrayList<ItemStack>(original.size());
        original.forEach(stack -> slots.add(stack.copy()));
        for (var entry : bill.entrySet()) {
            int need = entry.getValue();
            if (need <= 0) continue;
            var sample = stack(entry.getKey());
            for (var slot : slots) {
                if (ItemStack.isSameItemSameComponents(slot, sample)) {
                    int take = Math.min(need, slot.getCount());
                    slot.shrink(take);
                    need -= take;
                    if (need == 0) break;
                }
            }
            if (need > 0) return Result.MISSING;
        }
        for (var entry : bill.entrySet()) {
            if (entry.getValue() < 0 && !giveBack(slots, stack(entry.getKey()), -entry.getValue())) return Result.FULL;
        }
        if (commit) {
            for (int i = 0; i < slots.size(); i++) {
                if (!ItemStack.matches(original.get(i), slots.get(i))) inventory.setItem(i, slots.get(i));
            }
            inventory.setChanged();
        }
        return Result.OK;
    }

    private static boolean giveBack(List<ItemStack> slots, ItemStack sample, int count) {
        for (var slot : slots) {
            if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, sample)) {
                int moved = Math.clamp(slot.getMaxStackSize() - slot.getCount(), 0, count);
                slot.grow(moved);
                count -= moved;
                if (count == 0) return true;
            }
        }
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).isEmpty()) {
                int moved = Math.min(count, sample.getMaxStackSize());
                slots.set(i, sample.copyWithCount(moved));
                count -= moved;
                if (count == 0) return true;
            }
        }
        return false;
    }
}
