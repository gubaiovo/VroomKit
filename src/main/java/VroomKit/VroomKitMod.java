package VroomKit;

import VroomKit.garage.DriveServer;
import VroomKit.workshop.Supplies;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod(VroomKitMod.MOD_ID)
public final class VroomKitMod {
    public static final String MOD_ID = "vroomkit";

    public VroomKitMod(ModContainer container, IEventBus bus) {
        Supplies.register(bus);
        DriveServer.register(bus);
        var info = container.getModInfo();
        var guide = new FieldGuide(info.getDisplayName(), info.getVersion().toString());
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> guide.register(event.getDispatcher()));
        System.getLogger(MOD_ID).log(System.Logger.Level.INFO, "{0} {1}", guide.name(), guide.version());
    }
}
