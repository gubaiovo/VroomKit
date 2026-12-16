package VroomKit;

import VroomKit.challenge.RewardReport;
import VroomKit.challenge.Studio;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One local guide. A summary is informational only. Claims always re-read the world ledger. */
public record Handbook(String version, RewardReport report, Studio project) implements CustomPacketPayload {
    public Handbook {
        if (project != null && project.mode() != Studio.Mode.DETAIL) throw new IllegalArgumentException("Not a saved work");
    }

    public Handbook(String version, RewardReport report) { this(version, report, null); }

    public Mode mode() { return report.mode(); }
    public int waiting() { return report.waiting(); }

    public enum Mode {
        SURVIVAL, PRACTICE, PLAIN_BOX, SCENE_BOX;

        public boolean freePlay() { return this == PLAIN_BOX || this == SCENE_BOX; }
        public boolean scenes() { return this != PLAIN_BOX; }
    }

    public enum Section {
        START("starter_box", "guide"),
        PARTS("brick", "tile", "slope", "curve_shell", "window", "light", "sticker"),
        SETUP("long_box", "board_short", "board_long", "drive_climb", "drive_even", "drive_dash", "spring_low", "spring_high"),
        TRACKS("launch", "straight", "corner", "track_slope", "bridge", "span"),
        SCENERY("meadow", "ridge", "planter", "wall", "roof", "lamp"),
        BOX("tire_road", "tire_tread", "pocket_ramp", "light_tray"),
        RIDES("loop_racer", "yard_kart"),
        PRIZES("series_key");

        public final List<String> items;
        Section(String... items) { this.items = List.of(items); }
    }

    public static final Type<Handbook> TYPE = new Type<>(Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "handbook"));
    public static final StreamCodec<RegistryFriendlyByteBuf, Handbook> CODEC =
            StreamCodec.ofMember(Handbook::write, Handbook::new);

    private Handbook(RegistryFriendlyByteBuf in) {
        this(in.readUtf(64), RewardReport.CODEC.decode(in), in.readBoolean() ? Studio.CODEC.decode(in) : null);
    }

    private void write(RegistryFriendlyByteBuf out) {
        out.writeUtf(version, 64);
        RewardReport.CODEC.encode(out, report);
        out.writeBoolean(project != null);
        if (project != null) Studio.CODEC.encode(out, project);
    }

    @Override public Type<Handbook> type() { return TYPE; }
}
