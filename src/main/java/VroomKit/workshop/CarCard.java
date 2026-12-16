package VroomKit.workshop;

import VroomKit.Handbook.Mode;
import VroomKit.VroomKitMod;
import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** A single page of short labels and one full-size preview. Only the plate goes back to the server. */
public record CarCard(UUID token, int page, int total, List<Row> rows, int index, Info car,
                      boolean creative, boolean archive, Mode mode) implements CustomPacketPayload {
    public static final int PAGE = 5;
    public enum State { UNPAIRED, MISSING, MISSING_DISPLAYED, BOXED, DISPLAYED, DRIVING }
    public record Row(String id, String name) {
        public String code() { return id.substring(4, 12); }
    }

    public record Info(State state, String series, String source, boolean modified, boolean inHand,
                       String author, String note, String paint, Assembly build) {
        public Shell body() { return build.body(); }
        public Tuning tuning() { return build.tuning(); }
        public Tires tires() { return tuning().tires(); }

        private Info(RegistryFriendlyByteBuf in) {
            this(in.readEnum(State.class), in.readUtf(20), in.readUtf(60), in.readBoolean(), in.readBoolean(),
                    in.readUtf(32), in.readUtf(96), in.readUtf(16), Assembly.read(in));
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeEnum(state);
            out.writeUtf(series, 20);
            out.writeUtf(source, 60);
            out.writeBoolean(modified);
            out.writeBoolean(inHand);
            out.writeUtf(author, 32);
            out.writeUtf(note, 96);
            out.writeUtf(paint, 16);
            build.write(out);
        }
    }

    public static final Type<CarCard> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "collection"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CarCard> CODEC =
            StreamCodec.ofMember(CarCard::write, CarCard::new);

    public CarCard {
        rows = List.copyOf(rows);
        if (rows.size() > PAGE || (car == null) != rows.isEmpty()
                || car != null && (index < 0 || index >= rows.size())) throw new IllegalArgumentException("Bad selection");
    }

    private CarCard(RegistryFriendlyByteBuf in) {
        this(in.readUUID(), in.readVarInt(), in.readVarInt(), readRows(in), in.readVarInt(),
                in.readBoolean() ? new Info(in) : null, in.readBoolean(), in.readBoolean(), in.readEnum(Mode.class));
    }

    private static List<Row> readRows(RegistryFriendlyByteBuf in) {
        int count = in.readVarInt();
        if (count < 0 || count > PAGE) throw new IllegalArgumentException("Bad garage page");
        var rows = new ArrayList<Row>();
        for (int i = 0; i < count; i++) rows.add(new Row(in.readUtf(36), in.readUtf(48)));
        return rows;
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeUUID(token);
        out.writeVarInt(page);
        out.writeVarInt(total);
        out.writeVarInt(rows.size());
        for (var row : rows) {
            out.writeUtf(row.id(), 36);
            out.writeUtf(row.name(), 48);
        }
        out.writeVarInt(index);
        out.writeBoolean(car != null);
        if (car != null) car.write(out);
        out.writeBoolean(creative);
        out.writeBoolean(archive);
        out.writeEnum(mode);
    }

    @Override public Type<CarCard> type() { return TYPE; }

    public record Inscription(UUID token, String name, String author, String note, String paint)
            implements CustomPacketPayload {
        public static final Type<Inscription> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "inscription"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Inscription> CODEC =
                StreamCodec.ofMember(Inscription::write, Inscription::new);

        private Inscription(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readUtf(48), in.readUtf(32), in.readUtf(96), in.readUtf(16));
        }
        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeUtf(name, 48);
            out.writeUtf(author, 32);
            out.writeUtf(note, 96);
            out.writeUtf(paint, 16);
        }

        @Override public Type<Inscription> type() { return TYPE; }
    }
}
