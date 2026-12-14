package VroomKit;

import net.neoforged.fml.common.Mod;

@Mod(VroomKitMod.MOD_ID)
public final class VroomKitMod {
    public static final String MOD_ID = "vroomkit";

    public VroomKitMod() {
        System.getLogger(MOD_ID).log(System.Logger.Level.INFO, "VroomKit development entry loaded");
    }
}
