package VroomKit.garage;

import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/** A local, immutable design snapshot. It carries no vehicle, player or inventory reference. */
record Blueprint(Key key, String title, Vehicle.Spec spec) {
    record Key(String workId, int revision) {
        private static final Pattern FORMAT = Pattern.compile("work_[0-9a-f]{32}");

        Key {
            if (!FORMAT.matcher(workId).matches() || revision < 1) {
                throw new IllegalArgumentException("Invalid blueprint revision");
            }
        }

        // Private, per-car revision stream. A design never stores or exports a vehicle ID.
        static String history(Vehicle.Id car) {
            var id = UUID.nameUUIDFromBytes(("vroomkit:swaps/" + car.value()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return "work_" + id.toString().replace("-", "");
        }

        static Key fresh() {
            return new Key("work_" + UUID.randomUUID().toString().replace("-", ""), 1);
        }

        String shortCode() {
            return workId.substring(5, 13);
        }
    }

    Blueprint {
        Objects.requireNonNull(key);
        Vehicle.checkName(title);
        Objects.requireNonNull(spec);
    }
}
