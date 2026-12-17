package VroomKit.garage;

import VroomKit.challenge.Discovery;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/** One account per player and save. Unclaimed quantities stay in the account, never as drops. */
final class Inbox {
    private static final String RECEIPT = "vroomkit_delivery";
    record Pending(UUID parcel, InventoryCommit batch) {}

    record Account(UUID owner, UUID revision, String receipt, List<Parcel> parcels, Pending pending) {
        Account {
            Objects.requireNonNull(owner);
            Objects.requireNonNull(revision);
            if (!receipt.isEmpty()) UUID.fromString(receipt);
            parcels = List.copyOf(parcels);
            var ids = new HashSet<UUID>();
            var boxes = new HashSet<UUID>();
            var cars = new HashSet<Vehicle.Id>();
            var discoveries = new HashSet<Discovery>();
            for (var p : parcels) {
                if (!owner.equals(p.owner()) || !ids.add(p.id()) || p.box() != null && !boxes.add(p.box())
                        || p.car() != null && !cars.add(p.car())) {
                    throw new WorldFile.Fault("Conflicting ownership in delivery account");
                }
                var prize = Discovery.forSource(p.source());
                if (prize != null && (!discoveries.add(prize) || parcels.stream().noneMatch(parent ->
                        parent.source().equals(prize.stage) && prize.receipt(parent.id()).equals(p.id())))) {
                    throw new WorldFile.Fault("Missing or repeated discovery source");
                }
            }
            if (pending != null) {
                var found = find(parcels, pending.parcel());
                found.paid(pending.batch()); // re-check the in-flight amount when reopening
            }
        }

        static Account empty(UUID owner) { return new Account(owner, UUID.randomUUID(), "", List.of(), null); }

        private static Parcel find(List<Parcel> parcels, UUID id) {
            return parcels.stream().filter(p -> p.id().equals(id)).findFirst()
                    .orElseThrow(() -> new WorldFile.Fault("Missing delivery"));
        }

        Parcel get(UUID id) { return find(parcels, id); }

        Parcel discovered(Discovery discovery) {
            return parcels.stream().filter(p -> p.source().equals(discovery.source())).findFirst().orElse(null);
        }

        boolean received(Discovery discovery) {
            var gift = discovered(discovery);
            return gift != null && gift.remaining() == 0;
        }

        UUID runOf(Parcel parcel) {
            var prize = Discovery.forSource(parcel.source());
            if (prize == null) return parcel.id();
            return parcels.stream().filter(p -> p.source().equals(prize.stage)
                    && prize.receipt(p.id()).equals(parcel.id())).findFirst().orElseThrow().id();
        }

        List<UUID> waitingRuns() {
            return parcels.stream().filter(p -> p.remaining() > 0).map(this::runOf).distinct().toList();
        }

        // Resolve the second receipt on the server. Never accept a child id from an unrelated run.
        List<Parcel> forClaim(UUID expected, UUID id) {
            if (!revision.equals(expected) || pending != null) return List.of();
            var parent = parcels.stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
            if (parent == null || Discovery.forSource(parent.source()) != null) return List.of();
            var prize = Discovery.forStage(parent.source());
            var child = prize == null ? null : discovered(prize);
            var result = new ArrayList<Parcel>(2);
            if (parent.remaining() != 0) result.add(parent);
            if (child != null && child.remaining() != 0 && prize.receipt(id).equals(child.id())) result.add(child);
            return List.copyOf(result);
        }

        // A resumed withdrawal may already have posted either receipt. A later win only pays its normal bill.
        Parcel bonus(CourseRun run) {
            var d = run.discovery();
            if (d == null) return null;
            var prior = discovered(d);
            return prior == null || prior.id().equals(d.receipt(run.id())) ? Parcel.discovery(run) : null;
        }

        boolean issued(UUID box) {
            return parcels.stream().anyMatch(p -> box.equals(p.box()) && p.line(Parcel.CASE).remaining() == 0);
        }

        List<Parcel> waiting() { return parcels.stream().filter(p -> p.remaining() > 0).toList(); }

        Account grant(Parcel incoming) {
            if (pending != null) throw new WorldFile.Fault("Recover previous batch first");
            for (var existing : parcels) {
                if (existing.id().equals(incoming.id())) {
                    if (!existing.sameGrant(incoming)) throw new WorldFile.Fault("Conflicting grant");
                    return this;
                }
            }
            var next = new ArrayList<>(parcels);
            next.add(incoming);
            return new Account(owner, UUID.randomUUID(), receipt, next, null);
        }

        Account prepare(UUID expected, UUID parcel, InventoryCommit batch) {
            if (pending != null || !revision.equals(expected) || receipt.equals(batch.id().toString())) {
                throw new WorldFile.Fault("Stale delivery");
            }
            return new Account(owner, UUID.randomUUID(), receipt, parcels, new Pending(parcel, batch));
        }

        Account finish(UUID batch) {
            if (pending == null && receipt.equals(batch.toString())) return this;
            if (pending == null || !pending.batch().id().equals(batch)) throw new WorldFile.Fault("Unexpected receipt");
            var next = new ArrayList<>(parcels);
            var current = get(pending.parcel());
            next.set(next.indexOf(current), current.paid(pending.batch()));
            return new Account(owner, UUID.randomUUID(), batch.toString(), next, null);
        }
    }

    private final ServerPlayer player;
    private final WorldFile<Account> file;
    private Account state;

    Inbox(ServerPlayer player) {
        this.player = player;
        var path = WorldFile.folder(player.level().getServer()).resolve("inbox-" + player.getUUID() + ".vk");
        file = new WorldFile<>(path, Account.class);
        state = file.read();
        if (state == null) state = Account.empty(player.getUUID());
        if (!state.owner().equals(player.getUUID())) throw new WorldFile.Fault("Wrong delivery account");
        if (state.pending() != null) complete();
        if (!InventoryCommit.receipt(player, RECEIPT).equals(state.receipt())) {
            throw new WorldFile.Fault("Player save and delivery account disagree");
        }
    }

    Account account() { return state; }

    private void write(Account next) {
        file.put(state.parcels().isEmpty() ? null : state, next);
        state = next;
    }

    Parcel grant(Parcel incoming) {
        var posted = state.grant(incoming);
        if (posted != state) write(posted);
        return state.get(incoming.id());
    }

    // Each delivery keeps its own crash-safe checkpoint, including when only the gift still fits.
    int claimRun(UUID expected, UUID id) {
        var bills = state.forClaim(expected, id);
        if (bills.isEmpty()) return -1;
        int left = 0;
        for (var bill : bills) {
            var result = claim(state.revision(), bill.id(), -1, Integer.MAX_VALUE);
            if (result == null) return -1;
            left += result.remaining();
        }
        return left;
    }

    Parcel claim(UUID revision, UUID id, int index, int requested) {
        if (!revision.equals(state.revision()) || player.containerMenu != player.inventoryMenu
                || !player.inventoryMenu.getCarried().isEmpty() || DriveServer.busy(player)
                || !DriveServer.allowed(player) || state.parcels().stream().noneMatch(p -> p.id().equals(id))) return null;
        var parcel = state.get(id);
        if (index < -1 || index >= parcel.lines().size() || requested < 1) return null;
        var plan = new InventoryCommit.Plan(player);
        for (int i = 0; i < parcel.lines().size(); i++) {
            var line = parcel.lines().get(i);
            if (line.remaining() == 0 || index >= 0 && i != index) continue;
            plan.add(line.item(), parcel.stack(line.item()), Math.min(requested, line.remaining()));
        }
        var batch = plan.batch();
        if (batch == null) return parcel;
        InventoryCommit.checkpoint(player);
        write(state.prepare(revision, id, batch));
        complete();
        return state.get(id);
    }

    private void complete() {
        var transfer = state.pending();
        var parcel = state.get(transfer.parcel());
        var batch = transfer.batch();
        batch.apply(player, RECEIPT, state.receipt(), parcel::stack, () -> {
            if (batch.slots().stream().anyMatch(s -> parcel.isCar(s.item()))) {
                GarageData.receive(player.level().getServer(), parcel.vehicle());
            }
        });
        write(state.finish(batch.id()));
        player.inventoryMenu.broadcastChanges();
    }
}
