package VroomKit.workshop;

import VroomKit.motion.Tuning;
import net.minecraft.network.RegistryFriendlyByteBuf;

/** A checked build, without paint or identity. Only a draft can contain conflicts. */
public record Assembly(Shell body, Tuning tuning) {
    public Assembly {
        if (body.board() != tuning.board()) throw new IllegalArgumentException("Wrong board");
        body.checked();
    }

    static Assembly read(RegistryFriendlyByteBuf in) {
        var tuning = Tuning.decode(in.readVarInt());
        return new Assembly(Shell.unpack(in.readVarIntArray(Shell.LIMIT), tuning.board()), tuning);
    }

    void write(RegistryFriendlyByteBuf out) {
        out.writeVarInt(tuning.code());
        out.writeVarIntArray(body.packed());
    }
}
