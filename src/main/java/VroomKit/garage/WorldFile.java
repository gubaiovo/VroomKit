package VroomKit.garage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.Strictness;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Server-thread write-ahead records. A return from put means the new snapshot is on disk,
 * not merely marked dirty for the next world autosave. Only mod-owned filenames are used.
 */
final class WorldFile<T> {
    private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).serializeNulls().create();
    private static final int LIMIT = 16 * 1024 * 1024;
    private static final int HEADER = 0x564b0100; // VK, format 1, flags 0
    private final Path path;
    private final Class<T> type;

    static final class Fault extends RuntimeException {
        Fault(String reason) { super(reason); }
        Fault(String reason, Throwable cause) { super(reason, cause); }
    }

    static Path folder(MinecraftServer server) {
        return server.getWorldPath(LevelResource.DATA).resolve("vroomkit");
    }

    WorldFile(Path path, Class<T> type) {
        this.path = path;
        this.type = type;
    }

    T read() {
        try {
            if (Files.isSymbolicLink(path.getParent())) throw new Fault("Linked data directory");
            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return null;
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > LIMIT) {
                throw new Fault("Invalid journal " + path.getFileName());
            }
            var bytes = ByteBuffer.wrap(Files.readAllBytes(path));
            if (bytes.getInt() != HEADER) throw new Fault("Unknown journal format");
            var checksum = new byte[32];
            bytes.get(checksum);
            var body = new byte[bytes.remaining()];
            bytes.get(body);
            if (!MessageDigest.isEqual(checksum, hash(body))) throw new Fault("Journal checksum mismatch");
            return Objects.requireNonNull(JSON.fromJson(new String(body, StandardCharsets.UTF_8), type));
        } catch (Fault problem) {
            throw problem;
        } catch (IOException | RuntimeException problem) {
            throw new Fault("Cannot read " + path.getFileName(), problem);
        }
    }

    void put(T expected, T next) {
        if (!Objects.equals(expected, read())) throw new Fault("Journal changed: " + path.getFileName());
        if (Objects.requireNonNull(next).equals(expected)) return;
        try {
            var data = JSON.toJson(next, type).getBytes(StandardCharsets.UTF_8);
            if (data.length > LIMIT - 36) throw new Fault("Journal size limit reached");
            var bytes = ByteBuffer.allocate(data.length + 36).putInt(HEADER).put(hash(data)).put(data).flip();
            Files.createDirectories(path.getParent());
            var temp = Files.createTempFile(path.getParent(), path.getFileName().toString(), ".new");
            try {
                try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                    while (bytes.hasRemaining()) channel.write(bytes);
                    channel.force(true);
                }
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException | RuntimeException problem) {
            throw new Fault("Cannot commit " + path.getFileName(), problem);
        }
    }

    private static byte[] hash(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
