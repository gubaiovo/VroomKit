package VroomKit.workshop;

import VroomKit.VroomKitMod;
import VroomKit.garage.RoadBlock;
import VroomKit.garage.SceneBlock;
import VroomKit.garage.SpanItem;
import VroomKit.motion.Tuning;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Craftable parts only. The paired controller is registered by the garage. */
public final class Supplies {
    private Supplies() {}

    public static void register(IEventBus bus) {
        var items = DeferredRegister.createItems(VroomKitMod.MOD_ID);
        items.registerItem("span", SpanItem::new);
        items.registerSimpleItem("series_key");
        items.registerSimpleItem("tire_tread");
        items.registerSimpleItem("tire_road");
        for (var part : Tuning.Drive.values()) items.registerSimpleItem(part.item);
        for (var part : Tuning.Spring.values()) items.registerSimpleItem(part.item);
        items.registerSimpleItem("brick");
        items.registerSimpleItem("tile");
        items.registerSimpleItem("slope");
        items.registerSimpleItem("curve_shell");
        items.registerSimpleItem("window");
        items.registerSimpleItem("light");
        items.registerSimpleItem("sticker");
        RoadBlock.register(bus, items);
        SceneBlock.register(bus, items);
        items.register(bus);
    }
}
