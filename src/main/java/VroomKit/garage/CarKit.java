package VroomKit.garage;

import VroomKit.VroomKitMod;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** One inventory slot for the box and its controller. The authoritative car stays in Garage. */
final class CarKit extends Item {
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(VroomKitMod.MOD_ID);
    private static final DeferredItem<CarKit> KIT = ITEMS.registerItem("car_kit", CarKit::new, p -> p.stacksTo(1));

    static final DeferredItem<SeriesCase> CASE = ITEMS.registerItem("starbridge_case", SeriesCase::new, p -> p.stacksTo(1));
    static final DeferredItem<GuideBook> GUIDE = ITEMS.registerItem("guide", GuideBook::new, p -> p.stacksTo(1));
    private static final DeferredItem<CarKit> STARTER = ITEMS.registerItem("starter_box", CarKit::new, p -> p.stacksTo(1));

    private static final DeferredItem<CarKit> LONG = ITEMS.registerItem("long_box", CarKit::new, p -> p.stacksTo(1));
    private static final DeferredItem<CarKit> SHORT_FRAME = ITEMS.registerItem("board_short", CarKit::new, p -> p.stacksTo(1));
    private static final DeferredItem<CarKit> LONG_FRAME = ITEMS.registerItem("board_long", CarKit::new, p -> p.stacksTo(1));

    private CarKit(Properties properties) {
        super(properties);
    }

    static void give(ServerPlayer player, Garage garage, Vehicle.Id id) {
        var car = garage.owned(player.getUUID(), id);
        if (car.state() != Vehicle.State.BOXED) {
            player.sendSystemMessage(message("deployed"));
            return;
        }
        var inventory = player.getInventory();
        var key = new Garage.Key(id, car.holderVersion());
        int slot = -1;
        if (key.version() > 1) {
            for (int i = 0; i < inventory.getNonEquipmentItems().size(); i++) {
                if (key.equals(read(inventory.getItem(i)))) {
                    slot = i;
                    break;
                }
            }
            if (slot == -1 && key.equals(read(player.getOffhandItem()))) {
                player.sendSystemMessage(message("offhand"));
                return;
            }
        }
        if (slot == -1) {
            slot = inventory.getFreeSlot();
            if (slot == -1) {
                player.sendSystemMessage(message("full"));
                return;
            }
            var stack = new ItemStack(KIT.get());
            bind(stack, garage.pair(player.getUUID(), id));
            inventory.setItem(slot, stack);
            player.inventoryMenu.broadcastChanges();
        }
        if (Inventory.isHotbarSlot(slot)) {
            inventory.setSelectedSlot(slot);
            player.connection.send(new ClientboundSetHeldSlotPacket(slot));
            player.sendSystemMessage(message("ready", id.shortCode()));
        } else {
            player.sendSystemMessage(message("inventory", id.shortCode()));
        }
    }

    static ItemStack boxed(Vehicle paired) {
        var stack = new ItemStack(KIT.get());
        bind(stack, paired);
        return stack;
    }

    private static void bind(ItemStack stack, Vehicle paired) {
        var tag = new CompoundTag();
        tag.putString("car_id", paired.id().value());
        tag.putLong("holder_version", paired.holderVersion());
        var data = new CompoundTag();
        data.put(VroomKitMod.MOD_ID, tag);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        stack.set(DataComponents.ITEM_NAME, message("name", paired.id().shortCode()));
    }

    // Craft previews, failed quick moves and recipe book icons must never create a car.
    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
        if (owner instanceof ServerPlayer player && player.tickCount % 5 == 0 && fresh(stack)
                && (stack.is(STARTER.get()) || stack.is(LONG.get()))) {
            openBox(player, stack);
        }
    }

    private static boolean fresh(ItemStack stack) {
        return stack.getItem() instanceof CarKit && !stack.is(KIT.get()) && stack.getCount() == 1
                && !stack.has(DataComponents.CUSTOM_DATA);
    }

    private static void openBox(ServerPlayer player, ItemStack stack) {
        if (!DriveServer.allowed(player)) return;
        try {
            var garage = GarageData.open(player.level().getServer());
            var origin = stack.is(SHORT_FRAME.get()) ? Vehicle.Origin.SHORT_FRAME
                    : stack.is(LONG_FRAME.get()) ? Vehicle.Origin.LONG_FRAME
                    : stack.is(LONG.get()) ? Vehicle.Origin.LONG_STARTER : Vehicle.Origin.STARTER;
            String name = switch (origin) {
                case LONG_STARTER -> "L-01";
                case SHORT_FRAME -> "S-00";
                case LONG_FRAME -> "L-00";
                default -> "S-01";
            };
            var car = garage.create(player.getUUID(), name, origin);
            var paired = garage.pair(player.getUUID(), car.id());
            // A bare board stays available as a part until it is used in the main hand.
            if (origin == Vehicle.Origin.SHORT_FRAME || origin == Vehicle.Origin.LONG_FRAME) {
                player.setItemInHand(InteractionHand.MAIN_HAND, boxed(paired));
            } else bind(stack, paired);
            player.getInventory().setChanged();
            player.containerMenu.broadcastChanges();
            player.sendSystemMessage(message("unboxed", name, car.id().shortCode()));
        } catch (GarageData.Unavailable problem) {
            if (player.tickCount % 100 == 0) {
                player.sendOverlayMessage(Component.translatable("vroomkit.garage.error."
                        + (problem.reason == GarageData.Problem.UNSUPPORTED ? "unsupported" : "damaged")));
            }
        }
    }

    static boolean carries(ServerPlayer player, Garage.Key key) {
        return key.equals(read(player.getOffhandItem())) || player.getInventory().getNonEquipmentItems()
                .stream().anyMatch(stack -> key.equals(read(stack)));
    }

    static Garage.Key read(ItemStack stack) {
        if (!(stack.getItem() instanceof CarKit)) return null;
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getCompoundOrEmpty(VroomKitMod.MOD_ID);
        long version = tag.getLongOr("holder_version", 0);
        if (version < 2) return null;
        try {
            return new Garage.Key(new Vehicle.Id(tag.getStringOr("car_id", "")), version);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            if (context.getHand() == InteractionHand.MAIN_HAND) {
                if (fresh(stack)) openBox(player, stack);
                DriveServer.use(player, context.getClickedPos(), context.getClickedFace() == Direction.UP);
            } else {
                player.sendOverlayMessage(message("offhand"));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer owner && hand == InteractionHand.MAIN_HAND) {
            if (fresh(owner.getMainHandItem())) openBox(owner, owner.getMainHandItem());
            else DriveServer.use(owner, null, false);
        }
        return InteractionResult.SUCCESS;
    }

    static Component message(String id, Object... args) {
        return Component.translatable("vroomkit.drive." + id, args);
    }
}
