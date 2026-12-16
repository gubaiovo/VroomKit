package VroomKit.ride;

import VroomKit.VroomKitMod;
import VroomKit.challenge.Discovery;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One use per offer. The client chooses the product, never the price or the number of copies. */
public record RideCatalog(UUID token, int unlocked, Result result) implements CustomPacketPayload {
    public enum Result { OPEN, MADE, LOCKED, MISSING, FULL, STALE, REVIEW }
    public static final UUID OPEN = new UUID(0, 0);
    public static final Type<RideCatalog> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "ride_catalog"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RideCatalog> CODEC =
            StreamCodec.ofMember(RideCatalog::write, RideCatalog::new);

    private RideCatalog(RegistryFriendlyByteBuf in) {
        this(in.readUUID(), in.readVarInt(), in.readEnum(Result.class));
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeUUID(token);
        out.writeVarInt(unlocked);
        out.writeEnum(result);
    }

    public boolean has(Discovery d) { return (unlocked & (1 << d.ordinal())) != 0; }
    @Override public Type<RideCatalog> type() { return TYPE; }

    public record Request(UUID token, String product) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "remake"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC =
                StreamCodec.ofMember(Request::write, Request::new);

        private Request(RegistryFriendlyByteBuf in) { this(in.readUUID(), in.readUtf(40)); }
        private void write(RegistryFriendlyByteBuf out) {
            out.writeUUID(token);
            out.writeUtf(product, 40);
        }

        @Override public Type<Request> type() { return TYPE; }
    }
}
