package VroomKit.challenge;

import VroomKit.VroomKitMod;
import VroomKit.challenge.LocalWork.Pin;
import VroomKit.challenge.LocalWork.Pins;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;

/** A toy-only surface. Installation never replaces a world block or creates a loot-bearing entity. */
public record ToyLayout(BlockPos origin, Track track, Pins pins, BlockPos end, SiteParts fitted) {
    public ToyLayout(BlockPos origin, Track track, Pins pins, BlockPos end) {
        this(origin, track, pins, end, null);
    }

    public ToyLayout {
        origin = origin.immutable();
        if ((track != null ? 1 : 0) + (pins != null ? 1 : 0) + (end != null ? 1 : 0) != 1) {
            throw new IllegalArgumentException("Expected one layout");
        }
        if (fitted != null) {
            if (track == null || fitted.empty()) throw new IllegalArgumentException("No installed road pieces");
            track = fitted.resolve(track);
        }
    }

    public boolean present(int index) { return fitted == null || fitted.has(index); }

    public static ToyLayout at(BlockPos origin, LocalWork.Design design) {
        return switch (design) {
            case LocalWork.Road road -> new ToyLayout(origin, road.track(), null, null);
            case Pins pins -> new ToyLayout(origin, null, pins, null);
            case LocalWork.Body ignored -> throw new IllegalArgumentException("Not a site");
        };
    }

    public static ToyLayout bridge(Span span) { return new ToyLayout(span.from(), null, null, span.to()); }

    public Span span() { return new Span(origin, end); }

    public List<BlockPos> supports() {
        if (end != null) return List.of(origin, end);
        if (track != null) return cells(true, this::present);
        return pins.points().stream().map(p -> origin.offset(p.x(), p.y(), p.z())).toList();
    }

    /** Check every occupied voxel including headroom and the upper half of a wall or lamp. */
    public List<BlockPos> clearance() {
        if (end != null) return span().clearance().stream().sorted().toList();
        if (track == null) return supports();
        return cells(false, this::present);
    }

    /** New pieces must be clear of entities. The player may stand on an unchanged part of the road. */
    public List<BlockPos> additions(SiteParts before) {
        return cells(false, i -> present(i) && before.pieces().get(i) != track.part(i));
    }

    private List<BlockPos> cells(boolean groundOnly, IntPredicate include) {
        var cells = new LinkedHashSet<BlockPos>();
        for (int i = 0; i < track.tiles().size(); i++) {
            if (!include.test(i)) continue;
            var t = track.tiles().get(i);
            if (t.part() != Track.Part.BRIDGE || t.low() == 0) cells.add(origin.offset(t.x(), 0, t.z()));
            if (!groundOnly) {
                for (int y = (int) t.low(); y < t.high() + 1; y++) cells.add(origin.offset(t.x(), y, t.z()));
            }
        }
        for (int i = 0; i < track.props().size(); i++) {
            if (!include.test(i + track.tiles().size())) continue;
            var p = track.props().get(i);
            if (groundOnly && p.y() == 0) cells.add(origin.offset(p.x(), 0, p.z()));
            if (!groundOnly) {
                for (int y = p.y(); y < p.y() + p.part().height; y++) cells.add(origin.offset(p.x(), y, p.z()));
            }
        }
        return List.copyOf(cells);
    }

    public BlockPos tray() {
        var end = track.tiles().getLast();
        return origin.offset(end.x(), 0, end.z());
    }

    public List<AABB> deck() {
        if (end != null) return span().deck();
        if (track == null) return List.of();
        return TrackShape.boxes(origin, track, fitted);
    }

    public static ToyLayout read(RegistryFriendlyByteBuf in) {
        var anchor = in.readBlockPos();
        int kind = in.readUnsignedByte();
        if (kind == 2) return bridge(new Span(anchor, in.readBlockPos()));
        int count = in.readVarInt();
        if (count < 2 || count > Track.LIMIT) throw new IllegalArgumentException("Invalid layout length");
        if (kind == 0 || kind == 3 || kind == 4) {
            var tiles = new ArrayList<Track.Tile>();
            for (int i = 0; i < count; i++) {
                tiles.add(new Track.Tile(in.readByte(), in.readByte(), in.readEnum(Track.Part.class),
                        kind != 0 ? in.readUnsignedByte() : 0, kind != 0 ? in.readUnsignedByte() : 0));
            }
            int scenery = kind != 0 ? in.readVarInt() : 0;
            if (scenery < 0 || scenery > Track.PROP_LIMIT) throw new IllegalArgumentException("Invalid scenery count");
            var props = new ArrayList<Track.Prop>();
            for (int i = 0; i < scenery; i++) {
                props.add(new Track.Prop(in.readByte(), in.readUnsignedByte(), in.readByte(), in.readEnum(Track.Part.class)));
            }
            var track = new Track(tiles, props);
            if (kind == 4) return new ToyLayout(anchor, new LocalWork.Road(track).track(), null, null, SiteParts.read(in));
            if (track.layered() != (kind == 3)) throw new IllegalArgumentException("Wrong layout version");
            return at(anchor, new LocalWork.Road(track));
        }
        if (kind != 1 || count > Pins.LIMIT) throw new IllegalArgumentException("Invalid marker count");
        var points = new ArrayList<Pin>();
        for (int i = 0; i < count; i++) points.add(new Pin(in.readShort(), in.readByte(), in.readShort()));
        return new ToyLayout(anchor, null, new Pins(points, in.readBoolean()), null);
    }

    public void write(RegistryFriendlyByteBuf out) {
        out.writeBlockPos(origin);
        if (end != null) {
            out.writeByte(2);
            out.writeBlockPos(end);
        } else if (track != null) {
            boolean layered = fitted != null || track.layered();
            out.writeByte(fitted != null ? 4 : layered ? 3 : 0);
            out.writeVarInt(track.tiles().size());
            for (var tile : track.tiles()) {
                out.writeByte(tile.x());
                out.writeByte(tile.z());
                out.writeEnum(tile.part());
                if (layered) {
                    out.writeByte(tile.fromHalf());
                    out.writeByte(tile.toHalf());
                }
            }
            if (layered) {
                out.writeVarInt(track.props().size());
                for (var p : track.props()) {
                    out.writeByte(p.x());
                    out.writeByte(p.y());
                    out.writeByte(p.z());
                    out.writeEnum(p.part());
                }
            }
            if (fitted != null) fitted.write(out);
        } else {
            out.writeByte(1);
            out.writeVarInt(pins.points().size());
            for (var point : pins.points()) {
                out.writeShort(point.x());
                out.writeByte(point.y());
                out.writeShort(point.z());
            }
            out.writeBoolean(pins.stop());
        }
    }

    /** Delta, removal, or reset after changing worlds. Contains no inventory or file information. */
    public record Update(UUID id, ToyLayout layout, int passed, boolean lit) implements CustomPacketPayload {
        public static final UUID CLEAR = new UUID(0, 0);
        public static final Type<Update> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "toys"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC =
                StreamCodec.ofMember(Update::write, Update::new);

        private Update(RegistryFriendlyByteBuf in) {
            this(in.readUUID(), in.readBoolean() ? ToyLayout.read(in) : null, in.readVarInt(), in.readBoolean());
        }

        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(id);
            out.writeBoolean(layout != null);
            if (layout != null) layout.write(out);
            out.writeVarInt(passed);
            out.writeBoolean(lit);
        }

        @Override public Type<Update> type() { return TYPE; }
    }
}
