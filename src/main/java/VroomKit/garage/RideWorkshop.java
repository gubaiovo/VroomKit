package VroomKit.garage;

import VroomKit.challenge.Discovery;
import VroomKit.ride.RideCatalog;
import VroomKit.ride.RideCatalog.Result;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** A survival remake is a single inventory exchange. It never edits or reclaims the first receipt. */
final class RideWorkshop {
    private static final Map<ServerPlayer, UUID> OFFERS = new WeakHashMap<>();
    private static final String RECEIPT = "vroomkit_remake";

    private RideWorkshop() {}

    static void handle(ServerPlayer player, RideCatalog.Request request) {
        var ticket = OFFERS.remove(player);
        if (!Pages.ready(player) || !CourseJournal.rewarding(player)) {
            send(player, 0, Result.LOCKED);
            return;
        }
        try {
            var account = new Inbox(player).account();
            int mask = 0;
            for (var find : Discovery.values()) if (account.discovered(find) != null) mask |= 1 << find.ordinal();
            if (request.product().isEmpty() && RideCatalog.OPEN.equals(request.token())) {
                send(player, mask, Result.OPEN);
                return;
            }
            var find = Discovery.forSource(request.product());
            if (!request.token().equals(ticket)) send(player, mask, Result.STALE);
            else if (find == null || account.discovered(find) == null) send(player, mask, Result.LOCKED);
            else send(player, mask, make(player, find));
        } catch (WorldFile.Fault fault) {
            CourseJournal.report(player, fault);
            send(player, 0, Result.REVIEW);
        }
    }

    private static void send(ServerPlayer player, int mask, Result result) {
        var ticket = UUID.randomUUID();
        if (mask != 0) OFFERS.put(player, ticket);
        PacketDistributor.sendToPlayer(player, new RideCatalog(ticket, mask, result));
    }

    private static ItemStack sample(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id)));
    }

    private static Result make(ServerPlayer player, Discovery find) {
        var plan = new InventoryCommit.Plan(player);
        for (var id : find.ingredients) {
            if (id.equals("#minecraft:planks")) {
                if (!plan.takeOne(stack -> stack.is(ItemTags.PLANKS))) return Result.MISSING;
            } else {
                var item = sample(id).getItem();
                if (!plan.takeOne(stack -> stack.is(item))) return Result.MISSING;
            }
        }
        if (plan.add(find.source(), sample(find.source()), 1) != 1) return Result.FULL;
        var batch = plan.batch();
        batch.apply(player, RECEIPT, InventoryCommit.receipt(player, RECEIPT), RideWorkshop::sample, () -> {});
        player.inventoryMenu.broadcastChanges();
        return Result.MADE;
    }
}
