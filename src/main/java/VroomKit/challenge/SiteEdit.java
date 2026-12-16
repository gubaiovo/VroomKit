package VroomKit.challenge;

import VroomKit.VroomKitMod;
import VroomKit.challenge.CourseBook.Check;
import VroomKit.challenge.Track.Part;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** A fresh ticket follows each edit. Requests carry a slot, never an origin, bill or item stack. */
public record SiteEdit(UUID token, UUID site, String title, ToyLayout plan, SiteParts installed, boolean undo,
                       Note note, int amount, Check issue, Map<Part, Integer> missing) implements CustomPacketPayload {
    public enum Note { OPEN, OPEN_ROAD, RESUMED, PLACED, REMOVED, CHANGED, UNDONE, SAVED, BLOCKED, AIM, FULL,
        MISSING, SUPPORT, UNCHANGED, NAME, EXPIRED, CLOSED;

        public boolean warning() {
            return switch (this) {
                case BLOCKED, AIM, FULL, MISSING, SUPPORT, UNCHANGED, NAME, EXPIRED -> true;
                default -> false;
            };
        }
    }
    public enum Action { PLACE, REMOVE, REPLACE, ROAD, SCENERY, LEVEL, ALL, UNDO, SAVE, EXIT }

    public static final Type<SiteEdit> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "edit_site"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SiteEdit> CODEC =
            StreamCodec.ofMember(SiteEdit::write, SiteEdit::read);

    public SiteEdit {
        missing = Map.copyOf(missing);
        if (plan != null && (plan.track() == null || plan.fitted() != null)) throw new IllegalArgumentException("Bad plan");
    }

    public static SiteEdit closed(UUID site, Note note) {
        return new SiteEdit(ToyLayout.Update.CLEAR, site, "", null, SiteParts.EMPTY, false, note, 0, Check.CLEAR, Map.of());
    }

    private static SiteEdit read(RegistryFriendlyByteBuf in) {
        var site = in.readUUID();
        var note = in.readEnum(Note.class);
        if (!in.readBoolean()) return closed(site, note);
        var token = in.readUUID();
        var title = in.readUtf(100);
        var plan = ToyLayout.read(in);
        var pieces = SiteParts.read(in);
        boolean undo = in.readBoolean();
        int amount = in.readVarInt();
        var issue = new Check(in);
        int n = in.readUnsignedByte();
        if (n > Part.values().length) throw new IllegalArgumentException("Invalid material count");
        var missing = new EnumMap<Part, Integer>(Part.class);
        for (int i = 0; i < n; i++) missing.put(in.readEnum(Part.class), in.readVarInt());
        return new SiteEdit(token, site, title, plan, pieces, undo, note, amount, issue, missing);
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeUUID(site);
        out.writeEnum(note);
        out.writeBoolean(plan != null);
        if (plan == null) return;
        out.writeUUID(token);
        out.writeUtf(title, 100);
        plan.write(out);
        installed.write(out);
        out.writeBoolean(undo);
        out.writeVarInt(amount);
        issue.write(out);
        out.writeByte(missing.size());
        missing.forEach((part, count) -> { out.writeEnum(part); out.writeVarInt(count); });
    }

    @Override public Type<SiteEdit> type() { return TYPE; }

    public record Request(UUID token, Action action, int index, SiteAim aim, Part part, String name)
            implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "edit_piece"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC =
                StreamCodec.ofMember(Request::write, Request::new);

        private Request(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readEnum(Action.class), in.readVarInt(),
                    new SiteAim(in.readEnum(SiteParts.Group.class), in.readUnsignedByte()),
                    in.readBoolean() ? in.readEnum(Part.class) : null, in.readUtf(96));
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeEnum(action);
            out.writeVarInt(index);
            out.writeEnum(aim.group());
            out.writeByte(aim.level());
            out.writeBoolean(part != null);
            if (part != null) out.writeEnum(part);
            out.writeUtf(name, 96);
        }

        @Override public Type<Request> type() { return TYPE; }
    }
}
