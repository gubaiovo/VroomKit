package VroomKit.challenge;

import VroomKit.VroomKitMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Cosmetic notification after settlement. No response or claim action is required. */
public record SeriesResult(Starbridge prize) implements CustomPacketPayload {
    public static final Type<SeriesResult> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "series/result"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SeriesResult> CODEC =
            StreamCodec.of((out, value) -> out.writeEnum(value.prize()), in -> new SeriesResult(in.readEnum(Starbridge.class)));

    @Override public Type<SeriesResult> type() { return TYPE; }
}
