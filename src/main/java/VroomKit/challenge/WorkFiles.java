package VroomKit.challenge;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;

/** Explicit user-selected files. Import never follows a reference inside a design or creates a directory. */
public final class WorkFiles {
    public static final String FOLDER = "vroomkit/blueprints";
    private final Path root;

    public WorkFiles(Path game) { root = game.toAbsolutePath().normalize().resolve(FOLDER); }

    private void verify() throws IOException {
        if (Files.isSymbolicLink(root.getParent()) || Files.isSymbolicLink(root)) throw new IOException("Linked folder");
    }

    private static boolean json(Path path) {
        return path.getFileName() != null && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")
                && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
    }

    public List<String> names() throws IOException {
        verify();
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) return List.of();
        try (var files = Files.list(root)) {
            return files.filter(WorkFiles::json).map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    public LocalWork read(String name) throws IOException {
        return LocalWork.read(content(selected(name)));
    }

    public WorkCodec.Preview preview(String name) throws IOException {
        return WorkCodec.preview(content(selected(name)));
    }

    private Path selected(String name) throws IOException {
        verify();
        Path selected = root.resolve(name);
        if (!root.equals(selected.getParent()) || !name.equals(selected.getFileName().toString())) {
            throw new IOException("Expected a file in the blueprints folder");
        }
        return selected;
    }

    /** Only for a single file the player just dropped into the game window. */
    public static LocalWork dropped(Path file) throws IOException {
        return LocalWork.read(content(file));
    }

    public static WorkCodec.Preview preview(Path file) throws IOException {
        return WorkCodec.preview(content(file));
    }

    private static String content(Path file) throws IOException {
        if (!json(file)) throw new IOException("Select one local JSON file");
        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            var data = input.readNBytes(LocalWork.MAX_BYTES + 1);
            if (data.length > LocalWork.MAX_BYTES) throw new IOException("Blueprint too large");
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
        }
    }

    public static String name(LocalWork work) {
        return "vk-" + work.key().workId() + "-r" + work.key().revision() + ".json";
    }

    public String export(LocalWork work) throws IOException {
        verify();
        Files.createDirectories(root);
        verify();
        var name = name(work);
        var target = root.resolve(name);
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            if (work.equals(read(name))) return name;
            throw new java.nio.file.FileAlreadyExistsException(name);
        }
        var data = StandardCharsets.UTF_8.encode(work.json() + "\n");
        var temp = Files.createTempFile(root, ".export-", ".tmp");
        try {
            try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                while (data.hasRemaining()) channel.write(data);
                channel.force(true);
            }
            Files.move(temp, target);
        } finally {
            Files.deleteIfExists(temp);
        }
        return name;
    }
}
