package VroomKit.garage;

import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** A box in inventory is only a reference to a paid award in this save. */
final class SeriesCase extends Item {
    static final String POOL = "vroomkit:starbridge_v1";
    SeriesCase(Properties p) { super(p); }

    static ItemStack sealed(UUID id) {
        var stack = new ItemStack(CarKit.CASE.get());
        var tag = new CompoundTag();
        tag.putString("case", id.toString());
        tag.putString("pool", POOL);
        var data = new CompoundTag();
        data.put("vroomkit", tag);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }
}
