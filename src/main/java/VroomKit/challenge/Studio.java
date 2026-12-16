package VroomKit.challenge;

import VroomKit.VroomKitMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Paginated labels or one validated design. No file paths, world inventories or vehicle IDs in requests. */
public record Studio(UUID token, Tab tab, int page, int pages, List<Row> rows, Mode mode, String document,
                     boolean revisable, boolean unverified, Map<String, Integer> missing, boolean full,
                     String notice, Addition addition, Resume resume, Refund refund) implements CustomPacketPayload {
    public record Refund(String title, BlockPos origin, int count) {
        private Refund(RegistryFriendlyByteBuf in) { this(in.readUtf(100), in.readBlockPos(), in.readVarInt()); }
        private void write(RegistryFriendlyByteBuf out) {
            out.writeUtf(title, 100);
            out.writeBlockPos(origin);
            out.writeVarInt(count);
        }
    }

    public record Resume(int turns, boolean roadOnly) {}
    public static final UUID DROP = new UUID(0, 0);
    public static final int PAGE = 5;
    public static final int ROAD_ONLY = 4;
    static final int DOCUMENT = 24 * 1024;
    public enum Tab { SHELF, FILES, SITES }
    public enum Mode { LIST, DETAIL, IMPORT, CONFLICT, SHELL, SUBSTITUTE }
    public enum Action { SHELF, FILES, SITES, PICK, DROP, ACCEPT, CREATE, REVISE, FORK, BUILD, EXPORT, CLOSE, ATTACH, PLAN }
    public record Addition(BlockPos anchor, int turns, SiteParts partial, boolean editable) {
        private Addition(RegistryFriendlyByteBuf in) {
            this(in.readBlockPos(), in.readUnsignedByte(), in.readBoolean() ? SiteParts.read(in) : null, in.readBoolean());
        }
        private void write(RegistryFriendlyByteBuf out) {
            out.writeBlockPos(anchor);
            out.writeByte(turns);
            out.writeBoolean(partial != null);
            if (partial != null) partial.write(out);
            out.writeBoolean(editable);
        }
    }
    public record Row(String kind, String title, String caption) {
        private Row(RegistryFriendlyByteBuf in) { this(in.readUtf(24), in.readUtf(300), in.readUtf(96)); }
        private void write(RegistryFriendlyByteBuf out) {
            out.writeUtf(kind, 24);
            out.writeUtf(title, 300);
            out.writeUtf(caption, 96);
        }
    }

    public static final Type<Studio> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "studio"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Studio> CODEC = StreamCodec.ofMember(Studio::write, Studio::new);

    public Studio {
        rows = List.copyOf(rows);
        missing = Map.copyOf(missing);
    }

    private Studio(RegistryFriendlyByteBuf in) {
        this(in.readUUID(), in.readEnum(Tab.class), in.readVarInt(), in.readVarInt(), readRows(in),
                in.readEnum(Mode.class), in.readUtf(DOCUMENT), in.readBoolean(), in.readBoolean(),
                readBill(in), in.readBoolean(), in.readUtf(64),
                in.readBoolean() ? new Addition(in) : null,
                in.readBoolean() ? new Resume(in.readUnsignedByte(), in.readBoolean()) : null,
                in.readBoolean() ? new Refund(in) : null);
    }

    private static List<Row> readRows(RegistryFriendlyByteBuf in) {
        int count = in.readVarInt();
        if (count < 0 || count > PAGE) throw new IllegalArgumentException("Bad page length");
        var rows = new ArrayList<Row>();
        for (int i = 0; i < count; i++) rows.add(new Row(in));
        return rows;
    }

    private static Map<String, Integer> readBill(RegistryFriendlyByteBuf in) {
        int count = in.readVarInt();
        if (count < 0 || count > 24) throw new IllegalArgumentException("Bad bill");
        var missing = new HashMap<String, Integer>();
        for (int i = 0; i < count; i++) missing.put(in.readUtf(32), in.readVarInt());
        return missing;
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeUUID(token);
        out.writeEnum(tab);
        out.writeVarInt(page);
        out.writeVarInt(pages);
        out.writeVarInt(rows.size());
        for (var row : rows) row.write(out);
        out.writeEnum(mode);
        out.writeUtf(document, DOCUMENT);
        out.writeBoolean(revisable);
        out.writeBoolean(unverified);
        out.writeVarInt(missing.size());
        missing.forEach((name, count) -> {
            out.writeUtf(name, 32);
            out.writeVarInt(count);
        });
        out.writeBoolean(full);
        out.writeUtf(notice, 64);
        out.writeBoolean(addition != null);
        if (addition != null) addition.write(out);
        out.writeBoolean(resume != null);
        if (resume != null) {
            out.writeByte(resume.turns());
            out.writeBoolean(resume.roadOnly());
        }
        out.writeBoolean(refund != null);
        if (refund != null) refund.write(out);
    }

    @Override public Type<Studio> type() { return TYPE; }

    public record Request(UUID token, Action action, int index, String document) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "works"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC =
                StreamCodec.ofMember(Request::write, Request::new);

        private Request(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readEnum(Action.class), in.readVarInt(), in.readUtf(DOCUMENT));
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeEnum(action);
            out.writeVarInt(index);
            out.writeUtf(document, DOCUMENT);
        }

        @Override public Type<Request> type() { return TYPE; }
    }
}
