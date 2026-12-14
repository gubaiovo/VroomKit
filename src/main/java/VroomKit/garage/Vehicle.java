package VroomKit.garage;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/** One physical car. Only the owning world's garage assigns its identity. */
record Vehicle(Id id, UUID owner, long holderVersion, State state, String name, Spec spec,
               Optional<Blueprint.Key> source) {
    enum State { BOXED, DEPLOYED }
    enum Paint { AMBER, CYAN, RED }

    record Id(String value) {
        private static final Pattern FORMAT = Pattern.compile("car_[0-9a-f]{32}");

        Id {
            if (!FORMAT.matcher(value).matches()) throw new IllegalArgumentException("Invalid vehicle ID");
        }

        static Id fresh() {
            return new Id("car_" + UUID.randomUUID().toString().replace("-", ""));
        }

        String shortCode() {
            return value.substring(4, 12);
        }
    }

    // Only the original short chassis is available in this build.
    record Spec(String model, String shell, String tires, Paint paint) {
        static final Spec FACTORY = new Spec("vroomkit:short", "vroomkit:stock", "vroomkit:tire_road", Paint.AMBER);

        Spec {
            if (!"vroomkit:short".equals(model) || !"vroomkit:stock".equals(shell)
                    || !"vroomkit:tire_road".equals(tires)) {
                throw new IllegalArgumentException("Unsupported vehicle parts");
            }
            Objects.requireNonNull(paint);
        }

        Spec painted(Paint color) {
            return new Spec(model, shell, tires, color);
        }
    }

    Vehicle {
        Objects.requireNonNull(id);
        Objects.requireNonNull(owner);
        if (holderVersion < 1) throw new IllegalArgumentException("Invalid holder version");
        Objects.requireNonNull(state);
        checkName(name);
        Objects.requireNonNull(spec);
        Objects.requireNonNull(source);
    }

    static void checkName(String name) {
        if (name.isBlank() || name.codePointCount(0, name.length()) > 24
                || name.codePoints().anyMatch(c -> c == '§' || Character.isISOControl(c)
                || Character.getType(c) == Character.FORMAT || Character.getType(c) == Character.SURROGATE
                || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR)) {
            throw new IllegalArgumentException("Invalid display name");
        }
    }

    Vehicle in(State next) {
        return next == state ? this : new Vehicle(id, owner, holderVersion, next, name, spec, source);
    }

    Vehicle paired() {
        if (state != State.BOXED || holderVersion == Long.MAX_VALUE) {
            throw new IllegalArgumentException("Car cannot be paired");
        }
        return new Vehicle(id, owner, holderVersion + 1, state, name, spec, source);
    }

    Vehicle edited(String label, Spec appearance) {
        if (state != State.BOXED) throw new IllegalArgumentException("Pack the car before editing");
        return new Vehicle(id, owner, holderVersion, state, label, appearance, source);
    }
}
