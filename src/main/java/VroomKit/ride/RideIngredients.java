package VroomKit.ride;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Preview and exchange accept the same ordinary, unmodified stacks. */
public final class RideIngredients {
    private RideIngredients() {}

    public static boolean planks(String id) { return id.equals("#minecraft:planks"); }

    public static ItemStack icon(String id) {
        return new ItemStack(planks(id) ? Items.OAK_PLANKS : BuiltInRegistries.ITEM.getValue(Identifier.parse(id)));
    }

    public static boolean matches(String id, ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (planks(id)) return stack.is(ItemTags.PLANKS)
                && ItemStack.isSameItemSameComponents(stack, new ItemStack(stack.getItem()));
        return ItemStack.isSameItemSameComponents(stack, icon(id));
    }
}
