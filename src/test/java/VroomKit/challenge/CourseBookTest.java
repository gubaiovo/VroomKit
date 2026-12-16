package VroomKit.challenge;

import VroomKit.challenge.CourseBook.*;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CourseBookTest {
    private final RegistryFriendlyByteBuf buffer =
            new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
    private final UUID token = UUID.randomUUID();

    @AfterEach void release() { buffer.release(); }

    @Test
    void rotatedSurveysKeepTheRightConflictCellAndSupportAnUnboundCatalog() {
        var blocked = new Check(Problem.OCCUPIED, new BlockPos(-27, 76, 10));
        for (var stage : Official.ALL) for (var origin : new BlockPos[]{null, new BlockPos(-31, 74, 3)}) {
            for (int turns = 0; turns < 4; turns++) {
                var survey = new Survey(token, origin, Check.CLEAR, blocked, turns, origin != null, stage);
                Survey.CODEC.encode(buffer, survey);
                var site = new Site(origin, turns, origin != null, stage);
                Site.CODEC.encode(buffer, site);
                assertEquals(survey, Survey.CODEC.decode(buffer));
                assertEquals(turns % 2 == 0 ? Check.CLEAR : blocked, survey.check(turns));
                assertEquals(site, Site.CODEC.decode(buffer));
                assertFalse(buffer.isReadable());
            }
        }
    }

    @Test
    void trialUpdatesPreserveGateStopAndFeedback() {
        for (var hint : TrialStatus.Hint.values()) {
            var state = new TrialStatus(2, TrialStatus.REQUIRED, hint);
            TrialStatus.CODEC.encode(buffer, state);
            assertEquals(state, TrialStatus.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        }
    }

    @Test
    void aChoiceContainsOnlyTicketRotationAndActionAndUnknownActionsCancel() {
        for (var action : Action.values()) {
            var choice = new Choice(token, 3, action);
            Choice.CODEC.encode(buffer, choice);
            assertEquals(18, buffer.readableBytes());
            assertEquals(choice, Choice.CODEC.decode(buffer));
        }
        buffer.writeUUID(token).writeByte(0).writeVarInt(-1);
        assertEquals(Action.CLOSE, Choice.CODEC.decode(buffer).action());
        assertFalse(buffer.isReadable());
    }
}
