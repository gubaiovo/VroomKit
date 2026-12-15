package VroomKit.challenge;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StarbridgeTest {
    @Test void noFallbackToDifferentOddsIfCatalogIsMissingOrIncompatible() throws IOException {
        assertTrue(Starbridge.available());
        assertFalse(Starbridge.valid(null));
        try (var stream = Starbridge.class.getResourceAsStream("/vroomkit/series/starbridge_v1.json")) {
            var data = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            assertFalse(valid(data.replace("star_corner", "star_straight")));
            assertFalse(valid(data.replace("vroomkit:series_key", "minecraft:stick")));
            assertFalse(valid(data.replace("starbridge_v1", "starbridge_v2")));
            assertFalse(valid(data.replace("4", "6")));
            assertFalse(valid(data.replace("uniform_without_replacement_cycle", "arbitrary")));
        }
    }

    private static boolean valid(String data) {
        return Starbridge.valid(new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8)));
    }
}
