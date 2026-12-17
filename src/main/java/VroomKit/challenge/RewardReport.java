package VroomKit.challenge;

import VroomKit.Handbook.Mode;
import VroomKit.VroomKitMod;
import VroomKit.challenge.CourseBook.End;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** A bounded run list plus one expanded result. Browsing never creates an entitlement. */
public record RewardReport(Mode mode, Kind kind, End end, boolean survival, String stage, int turns,
                           UUID id, UUID revision, int index, int total, int waiting, String car, UUID box,
                           boolean opened, List<Line> lines, Notice notice, UUID firstRun, List<Row> rows) implements CustomPacketPayload {
    public static final UUID NONE = new UUID(0, 0);
    public static final int WINDOW = 4;
    public enum Kind { EMPTY, PRACTICE, INCOMPLETE, PAID, DRAW, REVIEW }
    public enum Find { NONE, MISSED, SENT, WAITING, PRIOR, PRIOR_WAITING }

    public record Row(UUID id, Kind kind, String stage, int win, int parts, int left, Find find) {
        public Row {
            if (win < 0 || parts < 0 || left < 0) throw new IllegalArgumentException("Bad reward summary");
        }
    }
    public enum Notice { NONE, FINISH, STALE, SPACE, RECEIVED }
    public enum Item { PART, CAR, BOX, RIDE }

    public record Line(Item type, String item, int due, int received) {
        public Line {
            if (due < 1 || due > 256 || received < 0 || received > due) throw new IllegalArgumentException("Bad balance");
        }
        public int left() { return due - received; }
    }

    public RewardReport {
        lines = List.copyOf(lines);
        rows = List.copyOf(rows);
        if (lines.size() > 32 || turns < 0 || turns > 3 || index < 0 || total < 0 || index >= Math.max(1, total)
                || waiting < 0 || waiting > total || rows.size() != Math.min(WINDOW, total - index / WINDOW * WINDOW)
                || total > 0 && !rows.get(index % WINDOW).id().equals(id)) {
            throw new IllegalArgumentException("Invalid result page");
        }
    }

    public static RewardReport empty(Mode mode, Kind kind) {
        return new RewardReport(mode, kind, End.UNKNOWN, false, "", 0, NONE, NONE, 0, 0, 0, "", NONE, false,
                List.of(), Notice.NONE, NONE, List.of());
    }

    public Find find() { return rows.isEmpty() ? Find.NONE : rows.get(index % WINDOW).find(); }

    public Official course() { return stage.isEmpty() ? null : Official.find(stage, 1); }

    public int due(Item type) {
        return lines.stream().filter(line -> line.type == type).mapToInt(Line::due).sum();
    }

    public int left(Item type) {
        return lines.stream().filter(line -> line.type == type).mapToInt(Line::left).sum();
    }

    public int remaining() { return lines.stream().mapToInt(Line::left).sum(); }

    public boolean delivered(Item type) { return due(type) > 0 && left(type) == 0; }

    public static final Type<RewardReport> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "reward_report"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RewardReport> CODEC =
            StreamCodec.ofMember(RewardReport::write, RewardReport::new);

    private RewardReport(RegistryFriendlyByteBuf in) {
        this(in.readEnum(Mode.class), in.readEnum(Kind.class), in.readEnum(End.class), in.readBoolean(),
                in.readUtf(40), in.readUnsignedByte(), in.readUUID(), in.readUUID(), in.readVarInt(), in.readVarInt(),
                in.readVarInt(), in.readUtf(36), in.readUUID(), in.readBoolean(), readLines(in), in.readEnum(Notice.class),
                in.readUUID(), readRows(in));
    }

    private static List<Row> readRows(RegistryFriendlyByteBuf in) {
        int count = in.readUnsignedByte();
        if (count > WINDOW) throw new IllegalArgumentException("Bad reward window");
        var rows = new ArrayList<Row>(count);
        for (int i = 0; i < count; i++) {
            rows.add(new Row(in.readUUID(), in.readEnum(Kind.class), in.readUtf(40), in.readVarInt(),
                    in.readVarInt(), in.readVarInt(), in.readEnum(Find.class)));
        }
        return rows;
    }

    private static List<Line> readLines(RegistryFriendlyByteBuf in) {
        int count = in.readVarInt();
        if (count < 0 || count > 32) throw new IllegalArgumentException("Bad reward list");
        var lines = new ArrayList<Line>();
        for (int i = 0; i < count; i++) {
            lines.add(new Line(in.readEnum(Item.class), in.readUtf(48), in.readVarInt(), in.readVarInt()));
        }
        return lines;
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeEnum(mode);
        out.writeEnum(kind);
        out.writeEnum(end);
        out.writeBoolean(survival);
        out.writeUtf(stage, 40);
        out.writeByte(turns);
        out.writeUUID(id);
        out.writeUUID(revision);
        out.writeVarInt(index);
        out.writeVarInt(total);
        out.writeVarInt(waiting);
        out.writeUtf(car, 36);
        out.writeUUID(box);
        out.writeBoolean(opened);
        out.writeVarInt(lines.size());
        for (var line : lines) {
            out.writeEnum(line.type);
            out.writeUtf(line.item, 48);
            out.writeVarInt(line.due);
            out.writeVarInt(line.received);
        }
        out.writeEnum(notice);
        out.writeUUID(firstRun);
        out.writeByte(rows.size());
        for (var row : rows) {
            out.writeUUID(row.id);
            out.writeEnum(row.kind);
            out.writeUtf(row.stage, 40);
            out.writeVarInt(row.win);
            out.writeVarInt(row.parts);
            out.writeVarInt(row.left);
            out.writeEnum(row.find);
        }
    }

    @Override public Type<RewardReport> type() { return TYPE; }
}
