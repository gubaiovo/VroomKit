package VroomKit.garage;

import VroomKit.motion.Tires;
import VroomKit.workshop.Shell;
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

    record Spec(String model, Tires tires, Paint paint, Shell body) {
        static final Spec FACTORY = new Spec("vroomkit:short", Tires.ROAD, Paint.AMBER, Shell.STOCK);

        Spec {
            Objects.requireNonNull(tires);
            if (!"vroomkit:short".equals(model)) {
                throw new IllegalArgumentException("Unsupported vehicle parts");
            }
            Objects.requireNonNull(paint);
            body.checked();
        }

        String shell() {
            return body.equals(Shell.STOCK) ? "vroomkit:stock" : "vroomkit:custom";
        }

        Spec painted(Paint color) {
            return new Spec(model, tires, color, body);
        }

        Spec assembled(Shell next, Tires set) {
            return new Spec(model, set, paint, next);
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
