package VroomKit.workshop;

import VroomKit.VroomKitMod;
import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/** Read-only model input. It carries no ownership, payment or control rights. */
public record Appearance(Shell body, String paint, Tuning tuning, int angle) {
    public Appearance(Shell body, String paint, Tires tires, int angle) {
        this(body, paint, Tuning.standard(body.board(), tires), angle);
    }

    public Tires tires() { return tuning.tires(); }

    private static final Identifier MODEL = Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "assembled");

    public static Component summary(Tuning tuning) {
        var text = Component.empty();
        for (var id : new String[]{tuning.board().item(), tuning.drive().item, tuning.tires().item, tuning.spring().item}) {
            if (!text.getSiblings().isEmpty()) text.append(" · ");
            text.append(Component.translatable("vroomkit.workshop." + id));
        }
        return text;
    }

    public ItemStackTemplate model() {
        var data = new CompoundTag();
        data.putString("paint", paint);
        data.putInt("tuning", tuning.code());
        data.putIntArray("pieces", body.packed());
        data.putInt("angle", angle);
        return new ItemStackTemplate(Items.PAPER, DataComponentPatch.builder()
                .set(DataComponents.ITEM_MODEL, MODEL).set(DataComponents.CUSTOM_DATA, CustomData.of(data)).build());
    }

    public static Appearance read(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        try {
            var tuning = Tuning.decode(data.getIntOr("tuning", data.getIntOr("tires", 0)));
            var body = data.getIntArray("pieces").map(a -> Shell.unpack(a, tuning.board()).checked())
                    .orElse(Shell.stock(tuning.board()));
            return new Appearance(body, data.getStringOr("paint", "amber"), tuning, data.getIntOr("angle", 0));
        } catch (IllegalArgumentException invalid) {
            return new Appearance(Shell.STOCK, "amber", Tires.ROAD, 0);
        }
    }
}
