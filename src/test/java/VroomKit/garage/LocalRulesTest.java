package VroomKit.garage;

import VroomKit.Handbook.Mode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class LocalRulesTest {
    @Test
    void normalAndPracticeSavesStayIndependent(@TempDir Path temp) throws IOException {
        var normal = temp.resolve("new");
        var testing = temp.resolve("practice-world");
        var a = temp.resolve("a");
        var b = temp.resolve("b");
        Files.createFile(Files.createDirectories(testing).resolve("practice"));
        Files.createFile(Files.createDirectories(a.resolve("practice")).resolve("plain_box"));
        Files.createFile(Files.createDirectories(b.resolve("practice")).resolve("scene_box"));
        assertEquals(Mode.PRACTICE, LocalRules.mode(testing, true));
        assertEquals(Mode.PLAIN_BOX, LocalRules.mode(a, true));
        assertFalse(LocalRules.mode(a, true).scenes());
        assertEquals(Mode.SCENE_BOX, LocalRules.mode(b, true));
        assertTrue(LocalRules.mode(b, true).scenes());
        assertTrue(LocalRules.mode(a, true).freePlay());
        assertTrue(LocalRules.mode(b, true).freePlay());
        assertEquals(Mode.SURVIVAL, LocalRules.mode(normal, true));
        assertEquals(Mode.PRACTICE, LocalRules.mode(normal, false));
        assertFalse(Files.exists(normal));
    }
}
