package VroomKit.garage;

import VroomKit.Handbook.Mode;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Optional per-world practice markers. Never creates markers, collects usage or changes a normal save. */
final class LocalRules {
    private LocalRules() {}

    static Mode mode(ServerPlayer player) {
        return mode(WorldFile.folder(player.level().getServer()), player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL);
    }

    static Mode mode(Path folder, boolean survival) {
        Path practice = folder.resolve("practice");
        if (Files.notExists(practice, NOFOLLOW_LINKS)) return survival ? Mode.SURVIVAL : Mode.PRACTICE;
        if (Files.isDirectory(practice, NOFOLLOW_LINKS)) {
            if (Files.isRegularFile(practice.resolve("plain_box"), NOFOLLOW_LINKS)) return Mode.PLAIN_BOX;
            if (Files.isRegularFile(practice.resolve("scene_box"), NOFOLLOW_LINKS)) return Mode.SCENE_BOX;
        }
        return Mode.PRACTICE;
    }

    static boolean challenges(ServerPlayer player) {
        if (!mode(player).freePlay()) return true;
        player.sendOverlayMessage(Component.translatable("vroomkit.guide.free_play"));
        return false;
    }
}
