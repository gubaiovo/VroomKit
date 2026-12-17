package VroomKit.client;

import VroomKit.VroomKitMod;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

import static VroomKit.control.DriveInput.*;

final class DriveKeys {
    private static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "driving"));
    static final KeyMapping HANDBOOK = key("handbook", InputConstants.KEY_U);
    static final KeyMapping CONNECT = key("connect", InputConstants.KEY_K);
    static final KeyMapping VIEW = key("view", InputConstants.KEY_V);
    static final KeyMapping RELEASE = key("release", InputConstants.KEY_J);
    static final KeyMapping STORE = key("pack", InputConstants.KEY_B);
    static final KeyMapping RESET = key("recover", InputConstants.KEY_R);
    static final KeyMapping EDGE = key("edge", InputConstants.KEY_G);
    static final KeyMapping UNDO = key("undo", InputConstants.KEY_Z);
    static final KeyMapping ROLL = key("tip", InputConstants.KEY_N);
    static final KeyMapping HONK = key("horn", InputConstants.KEY_H);
    static final KeyMapping FLIGHT_MODE = key("flight_mode", InputConstants.KEY_M);
    static final KeyMapping LOWER = key("descend", InputConstants.KEY_C);

    private DriveKeys() {}

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.vroomkit." + name, code, CATEGORY);
    }

    static void register(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(HANDBOOK);
        event.register(CONNECT);
        event.register(VIEW);
        event.register(RELEASE);
        event.register(STORE);
        event.register(RESET);
        event.register(ROLL);
        event.register(HONK);
        event.register(FLIGHT_MODE);
        event.register(LOWER);
        event.register(UNDO);
        event.register(EDGE);
    }

    static boolean clicked(KeyMapping mapping) {
        boolean pressed = mapping.consumeClick();
        while (mapping.consumeClick()) pressed = true;
        return pressed;
    }

    static int sample(Options o) {
        return (o.keyUp.isDown() ? FORWARD : 0) | (o.keyDown.isDown() ? REVERSE : 0)
                | (o.keyLeft.isDown() ? LEFT : 0) | (o.keyRight.isDown() ? RIGHT : 0)
                | (o.keySprint.isDown() ? FAST : 0) | (o.keyJump.isDown() ? BRAKE : 0);
    }

    static boolean descendOnSneak(Options o) {
        return !LOWER.isUnbound() && LOWER.getKey().equals(o.keyShift.getKey());
    }

    static int flight(Options o) {
        boolean lower = LOWER.isDown() || descendOnSneak(o) && o.keyShift.isDown();
        return (sample(o) & ~FAST) | AUTO_CRUISE | (lower ? FLY_DOWN : 0);
    }

    static void clear(Options o) {
        LOWER.setDown(false);
        o.keyUp.setDown(false);
        o.keyDown.setDown(false);
        o.keyLeft.setDown(false);
        o.keyRight.setDown(false);
        o.keyJump.setDown(false);
        o.keySprint.setDown(false);
        o.keyShift.setDown(false);
    }
}
