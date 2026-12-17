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

    @Test void aBlockedPlayerGetsAnOptionalStandingCellWithoutChangingTheClick() {
        var feet = new BlockPos(-3, 10, 6);
        var check = new Check(Problem.SELF, feet, feet.north());
        check.write(buffer);
        assertEquals(check, new Check(buffer));
        assertFalse(buffer.isReadable());
    }

    @Test
    void rotatedSurveysKeepTheRightConflictCellAndSupportAnUnboundCatalog() {
        var blocked = new Check(Problem.OCCUPIED, new BlockPos(-27, 76, 10));
        for (var stage : Official.ALL) for (var origin : new BlockPos[]{null, new BlockPos(-31, 74, 3)}) {
            for (int turns = 0; turns < 4; turns++) {
                var survey = new Survey(token, origin, Check.CLEAR, blocked, turns, origin != null, stage,
                        Footprint.Edge.SOUTH, origin == null ? null : UUID.randomUUID());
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

    @Test void installedScenesShareCollisionAndHeightWithTheLoanAndHaveTheCorrectTray() {
        var base = new BlockPos(-3, 70, 129);
        for (var stage : Official.ALL) for (int turn = 0; turn < 4; turn++) {
            var track = stage.layout(turn).track().relativeToStart();
            var layout = ToyLayout.at(base, new LocalWork.Road(track));
            var message = new ToyLayout.Update(token, layout, 0, false);
            ToyLayout.Update.CODEC.encode(buffer, message);
            assertEquals(message, ToyLayout.Update.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
            assertEquals(TrackShape.boxes(base, track), layout.deck());
            var tray = track.tiles().getLast();
            assertEquals(base.offset(tray.x(), 0, tray.z()), layout.tray());
            var space = layout.clearance();
            assertTrue(space.containsAll(layout.supports()));
            for (var p : track.props()) {
                assertTrue(space.contains(base.offset(p.x(), (int) Math.ceil(p.y() + p.part().height) - 1, p.z())));
            }
            for (var t : track.tiles()) {
                assertTrue(space.contains(base.offset(t.x(), (int) Math.ceil(t.high()), t.z())));
            }
        }
    }

    @Test void anElevatedBridgeDoesNotNeedDirtOrDeleteExistingTerrainBeneathIt() {
        var track = RouteDraft.start(false).click(10, 0, false).bridge(4, 6);
        var base = new BlockPos(50, 12, -2);
        var empty = ToyLayout.at(base, track.design());
        assertFalse(empty.clearance().contains(base.east(5)));
        assertTrue(empty.clearance().contains(base.east(5).above()));
        var grass = ToyLayout.at(base, track.decorate(5, 0, Track.Part.MEADOW, false).design());
        assertTrue(grass.supports().contains(base.east(5)));
        assertTrue(grass.clearance().contains(base.east(5)));
    }

    @Test void partialSitePacketsKeepOnlyInstalledGeometryAndRejectDuplicateSlots() {
        var plan = Official.find("vroomkit:c03", 1).layout(1).track().relativeToStart();
        var pieces = SiteParts.EMPTY.set(plan, 6, Track.Part.BRIDGE).set(plan, 115, Track.Part.MEADOW);
        var site = new ToyLayout(BlockPos.ZERO, plan, null, null, pieces);
        site.write(buffer);
        var read = ToyLayout.read(buffer);
        assertEquals(site, read);
        assertEquals(2, read.deck().size());
        assertFalse(buffer.isReadable());
        buffer.writeVarInt(2);
        for (int i = 0; i < 2; i++) {
            buffer.writeVarInt(6);
            buffer.writeEnum(Track.Part.BRIDGE);
        }
        assertThrows(IllegalArgumentException.class, () -> SiteParts.read(buffer));
    }

    @Test void placementPacketDistinguishesFullRecoveryFromChangingOneLayer() {
        var stage = LocalWork.example(Official.find("vroomkit:c03", 1));
        var site = ToyLayout.at(new BlockPos(33, 45, -120), stage.design());
        for (var mode : BuildOffer.Mode.values()) {
            var offer = new BuildOffer(token, UUID.randomUUID(), site, "Testing", mode, Check.CLEAR,
                    76, 3, false, mode == BuildOffer.Mode.RECOVER, mode.placing() ? Footprint.Edge.WEST : null,
                    mode.placing() ? site.origin().offset(3, 0, 1) : null, 3, mode.placing() ? UUID.randomUUID() : null);
            BuildOffer.CODEC.encode(buffer, offer);
            assertEquals(offer, BuildOffer.CODEC.decode(buffer));
            assertFalse(offer.ready());
            assertFalse(buffer.isReadable());
        }
    }

    @Test
    void trialUpdatesPreserveGateStopAndFeedback() {
        for (var alignment : TrialStatus.Alignment.values()) {
            for (var finding : TrialStatus.Finding.values()) {
                var trial = new TrialStatus(5, 0, TrialStatus.Hint.DRIVE, alignment, finding);
                TrialStatus.CODEC.encode(buffer, trial);
                assertEquals(trial, TrialStatus.CODEC.decode(buffer));
            }
        }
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
