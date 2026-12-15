package VroomKit.workshop;

import VroomKit.VroomKitMod;
import VroomKit.motion.Tires;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/** Read-only model input. It carries no ownership, payment or control rights. */
public record Appearance(Shell body, String paint, Tires tires, int angle) {
    private static final Identifier MODEL = Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "assembled");

    public ItemStackTemplate model() {
        var data = new CompoundTag();
        data.putString("paint", paint);
        data.putInt("tires", tires.code);
        data.putIntArray("pieces", body.packed());
        data.putInt("angle", angle);
        return new ItemStackTemplate(Items.PAPER, DataComponentPatch.builder()
                .set(DataComponents.ITEM_MODEL, MODEL).set(DataComponents.CUSTOM_DATA, CustomData.of(data)).build());
    }

    public static Appearance read(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        try {
            return new Appearance(data.getIntArray("pieces").map(Shell::unpack).orElse(Shell.STOCK),
                    data.getStringOr("paint", "amber"), Tires.decode(data.getIntOr("tires", 0)),
                    data.getIntOr("angle", 0));
        } catch (IllegalArgumentException invalid) {
            return new Appearance(Shell.STOCK, "amber", Tires.ROAD, 0);
        }
    }
}
