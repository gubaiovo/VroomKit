package VroomKit.garage;

import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.workshop.Assembly;
import VroomKit.workshop.Shell;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/** One physical car. Only the owning world's garage assigns its identity. */
record Vehicle(Id id, UUID owner, long holderVersion, State state, String name, Spec spec,
               Optional<Blueprint.Key> source, Plate plate, Origin origin) {
    enum State { BOXED, DEPLOYED }
    enum Paint { AMBER, CYAN, RED, MINT, COBALT, IVORY, HONEY, TANGERINE }
    enum Origin {
        STARTER, DESIGN, SPROUT, COMET, PAPER_MOON, REBUILT, LONG_STARTER, SHORT_FRAME, LONG_FRAME, BEE, POSTCAT;

        Spec starter() {
            return switch (this) {
                case STARTER -> Spec.FACTORY;
                case LONG_STARTER -> new Spec(Tuning.STOCK.withBoard(Tuning.Board.LONG), Paint.CYAN, Shell.stock(Tuning.Board.LONG));
                case SHORT_FRAME -> new Spec(Tuning.STOCK, Paint.AMBER, Shell.EMPTY);
                case LONG_FRAME -> new Spec(Tuning.STOCK.withBoard(Tuning.Board.LONG), Paint.CYAN,
                        new Shell(java.util.List.of(), Tuning.Board.LONG));
                default -> throw new IllegalArgumentException("Not a starter");
            };
        }
    }

    record Plate(String author, String note) {
        static final Plate EMPTY = new Plate("", "");

        Plate {
            if (!author.isEmpty()) checkText(author, 16);
            if (!note.isEmpty()) checkText(note, 48);
        }
    }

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

    record Spec(Assembly build, Paint paint) {
        static final Spec FACTORY = new Spec(Tuning.STOCK, Paint.AMBER, Shell.STOCK);

        Spec {
            Objects.requireNonNull(build);
            Objects.requireNonNull(paint);
        }

        Spec(Tuning tuning, Paint paint, Shell shell) { this(new Assembly(shell, tuning), paint); }

        Spec(String model, Tires tires, Paint paint, Shell shell) {
            this(Tuning.standard(Tuning.Board.fromId(model), tires), paint, shell);
        }

        Tuning tuning() { return build.tuning(); }
        String model() { return tuning().board().id(); }
        Shell body() { return build.body(); }
        Tires tires() { return tuning().tires(); }
        String shell() {
            return body().sameLayout(Shell.stock(tuning().board())) ? "vroomkit:stock" : "vroomkit:custom";
        }

        Spec painted(Paint color) { return new Spec(build, color); }
        Spec assembled(Assembly next) { return new Spec(next, paint); }
    }

    Vehicle {
        Objects.requireNonNull(id);
        Objects.requireNonNull(owner);
        if (holderVersion < 1) throw new IllegalArgumentException("Invalid holder version");
        Objects.requireNonNull(state);
        checkName(name);
        Objects.requireNonNull(spec);
        Objects.requireNonNull(source);
        Objects.requireNonNull(plate);
        Objects.requireNonNull(origin);
        if (source.isPresent() != (origin == Origin.DESIGN)) throw new IllegalArgumentException("Unlinked design");
    }

    static void checkName(String name) {
        checkText(name, 24);
    }

    private static void checkText(String name, int length) {
        if (name.isBlank() || name.codePointCount(0, name.length()) > length
                || name.codePoints().anyMatch(c -> c == '§' || Character.isISOControl(c)
                || Character.getType(c) == Character.FORMAT || Character.getType(c) == Character.SURROGATE
                || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR)) {
            throw new IllegalArgumentException("Invalid display name");
        }
    }

    String series() { return origin.name().toLowerCase(java.util.Locale.ROOT); }

    Vehicle in(State next) {
        return next == state ? this : new Vehicle(id, owner, holderVersion, next, name, spec, source, plate, origin);
    }

    Vehicle paired() {
        if (state != State.BOXED || holderVersion == Long.MAX_VALUE) {
            throw new IllegalArgumentException("Car cannot be paired");
        }
        return new Vehicle(id, owner, holderVersion + 1, state, name, spec, source, plate, origin);
    }

    Vehicle edited(String label, Spec appearance) {
        if (state != State.BOXED) throw new IllegalArgumentException("Pack the car before editing");
        return new Vehicle(id, owner, holderVersion, state, label, appearance, source, plate, origin);
    }

    Vehicle inscribed(String label, Plate text) {
        if (state != State.BOXED) throw new IllegalArgumentException("Pack before changing the nameplate");
        return new Vehicle(id, owner, holderVersion, state, label, spec, source, text, origin);
    }
}
