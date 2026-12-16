package VroomKit.client;

import com.mojang.logging.LogUtils;

/** Opt-in diagnostics for isolated play tests. No owner, world, position, title or free text. */
final class BuildTrace {
    private static final boolean ENABLED = Boolean.getBoolean("vroomkit.traceBuild");

    private BuildTrace() {}

    static void event(String stage, int amount) {
        if (ENABLED) LogUtils.getLogger().info("[VroomKit build] {} {}", stage, amount);
    }
}
