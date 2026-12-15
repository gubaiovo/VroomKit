package VroomKit.garage;

import VroomKit.motion.Tires;
import VroomKit.workshop.Draft;
import VroomKit.workshop.Part;
import VroomKit.workshop.Piece;
import VroomKit.workshop.Shell;
import VroomKit.workshop.Workbench;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static VroomKit.workshop.Workbench.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class AssemblyTest {
    private final UUID owner = UUID.randomUUID();
    private final AtomicInteger changes = new AtomicInteger();
    private final Garage garage = new Garage(changes::incrementAndGet);
    private final Vehicle car = garage.create(owner, "海风");
    private final Workbench.View view = garage.begin(owner, car.id());
    private final Workbench.Apply apply = new Workbench.Apply(view, Draft.cat());

    @Test
    void validatesBeforeChargingAndConsumesTheInvitationOnlyOnSuccess() {
        var original = garage.snapshot();
        assertEquals(STALE, garage.assemble(UUID.randomUUID(), apply, cost -> fail()));
        assertEquals(STALE, garage.assemble(owner, new Workbench.Apply(view.token(), 31, List.of(), 0), cost -> fail()));
        assertEquals(CONFLICT, garage.assemble(owner, new Workbench.Apply(view.token(), view.version(), List.of(-1), 0), cost -> fail()));
        var invalid = new Shell(List.of(new Piece(Part.WINDOW, 2, 1, 4, 0)));
        assertEquals(CONFLICT, garage.assemble(owner, new Workbench.Apply(view, invalid), cost -> fail()));
        assertEquals(MISSING, garage.assemble(owner, apply, cost -> MISSING));
        assertEquals(FULL, garage.assemble(owner, apply, cost -> FULL));
        assertEquals(original, garage.snapshot());
        assertEquals(1, changes.get());
        assertEquals(OK, garage.assemble(owner, apply, cost -> {
            assertEquals(Map.of("slope", 2, "curve_shell", 1), cost);
            return OK;
        }));
        assertEquals(STALE, garage.assemble(owner, apply, cost -> fail()));
        assertEquals(2, changes.get());
        var after = garage.owned(owner, car.id());
        assertEquals(car.holderVersion(), after.holderVersion());
        assertEquals(Draft.cat(), after.spec().body());
        assertEquals("vroomkit:custom", after.spec().shell());
    }

    @Test
    void validatesTiresAndShellTogetherAndBillsOnlyOneSetAcrossRetries() throws Exception {
        for (int code : new int[]{-1, 2, 256, Integer.MAX_VALUE}) {
            var forged = new Workbench.Apply(view.token(), view.version(), apply.pieces(), code);
            assertEquals(CONFLICT, garage.assemble(owner, forged, cost -> fail()));
        }
        var tires = new Workbench.Apply(view, Draft.cat(), Tires.TREAD);
        assertEquals(MISSING, garage.assemble(owner, tires, cost -> MISSING));
        assertEquals(car, garage.owned(owner, car.id()));
        assertEquals(OK, garage.assemble(owner, tires, cost -> {
            assertEquals(Map.of("tire_tread", 1, "tire_road", -1, "slope", 2, "curve_shell", 1), cost);
            return OK;
        }));
        assertEquals(STALE, garage.assemble(owner, tires, cost -> fail()));
        var design = garage.saveDesign(owner, car.id());
        var restored = GarageData.decode(GarageFormat.encode(garage.snapshot())).requireGarage();
        assertEquals(Tires.TREAD, restored.owned(owner, car.id()).spec().tires());
        assertEquals(Tires.TREAD, restored.rebuild(owner, design.key()).spec().tires());
        var rewind = new Workbench.Apply(restored.begin(owner, car.id()), Draft.cat(), Tires.ROAD);
        assertEquals(OK, restored.assemble(owner, rewind, cost -> {
            assertEquals(Map.of("tire_tread", -1, "tire_road", 1), cost);
            return OK;
        }));
    }

    @Test
    void oldInvitationsCannotOverwriteAnEditedCarOrAnotherSelection() {
        garage.edit(owner, car.id(), "新名字", Vehicle.Paint.RED);
        assertEquals(STALE, garage.assemble(owner, apply, cost -> fail()));
        var pending = garage.begin(owner, car.id());
        garage.create(owner, "海风");
        assertEquals(STALE, garage.assemble(owner, new Workbench.Apply(pending, Shell.EMPTY), cost -> fail()));
        assertEquals(Shell.STOCK, garage.owned(owner, car.id()).spec().body());
    }

    @Test
    void aRestoredBlueprintCarriesTheOldShellButNoInventoryOrWorkOrder() throws Exception {
        assertEquals(OK, garage.assemble(owner, apply, cost -> OK));
        var design = garage.saveDesign(owner, car.id());
        var back = garage.begin(owner, car.id());
        assertEquals(OK, garage.assemble(owner, new Workbench.Apply(back, Shell.STOCK), cost -> {
            assertEquals(Map.of("slope", -2, "curve_shell", -1), cost);
            return OK;
        }));
        var pending = new Workbench.Apply(garage.begin(owner, car.id()), Shell.EMPTY);
        var restored = GarageData.decode(GarageFormat.encode(garage.snapshot())).requireGarage();
        assertEquals(STALE, restored.assemble(owner, pending, cost -> fail()));
        assertEquals(Shell.STOCK, restored.owned(owner, car.id()).spec().body());
        assertEquals(Draft.cat(), restored.rebuild(owner, design.key()).spec().body());
    }
}
