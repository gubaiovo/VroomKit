package VroomKit.client;

import VroomKit.Handbook.Mode;
import VroomKit.challenge.CourseBook.End;
import VroomKit.challenge.Discovery;
import VroomKit.challenge.Official;
import VroomKit.challenge.RewardReport;
import VroomKit.challenge.RewardReport.*;
import VroomKit.workshop.Materials;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Display the actual position of the sealed case, never the last slot used to deliver it. */
final class Results {
    private static final net.minecraft.world.item.Item CASE = Materials.stack("starbridge_case").getItem();

    private Results() {}

    static Component text(String key, Object... args) {
        return Component.translatable("vroomkit.rewards." + key, args);
    }

    static Component giftName(RewardReport report) {
        return Component.translatable("item.vroomkit." + Discovery.forStage(report.stage()).ride.id);
    }

    static Component discovery(RewardReport report) {
        return text("gift." + report.find().name().toLowerCase(Locale.ROOT), giftName(report));
    }

    static Component clue(RewardReport report) {
        return Discovery.forStage(report.stage()) == Discovery.VANE
                ? text("vane_hint", DriveKeys.HONK.getTranslatedKeyMessage()) : text("ripple_hint");
    }

    static Component title(RewardReport report) {
        var stage = report.course();
        if (stage == null) return text(report.kind() == Kind.DRAW ? "draw" : "history");
        return courseTitle(stage);
    }

    static Component courseTitle(Official stage) {
        return Component.literal(stage.code() + "  ").append(
                Component.translatableWithFallback("vroomkit.course.name." + stage.key(), stage.title()));
    }

    static Component model(RewardReport report) {
        return Component.translatable("vroomkit.course.model." + report.course().manifest().vehicle().item);
    }

    static Component status(RewardReport report) {
        return text(switch (report.kind()) {
            case PRACTICE -> report.end() == End.PRACTICED ? "practice_win" : "practice_legacy";
            case INCOMPLETE -> report.end() == End.UNKNOWN ? "unpaid" : report.survival() ? "aborted" : "aborted_practice";
            case EMPTY -> "empty";
            case REVIEW -> "check";
            case PAID, DRAW -> report.remaining() == 0 ? "received" : "pending";
        });
    }

    static Component reason(RewardReport report) {
        return switch (report.kind()) {
            case PRACTICE -> text(report.end() == End.PRACTICED ? "practice_done" : "practice_only");
            case INCOMPLETE -> text("end." + report.end().name().toLowerCase(Locale.ROOT));
            case EMPTY -> text("first");
            case REVIEW -> Component.translatable("vroomkit.course.review");
            case PAID -> report.remaining() > 0 ? balance(report) : text("all_sent");
            case DRAW -> report.remaining() > 0 ? balance(report) : text("saved");
        };
    }

    static Component balance(RewardReport report) {
        if (report.left(Item.RIDE) > 0) return text("gift_balance", report.left(Item.PART), report.left(Item.CAR),
                report.left(Item.BOX), giftName(report));
        return text("balance", report.left(Item.PART), report.left(Item.CAR), report.left(Item.BOX));
    }

    static Component mode(Mode mode) {
        return text(mode == Mode.PRACTICE && Minecraft.getInstance().player.isCreative()
                ? "creative" : "mode." + mode.name().toLowerCase(Locale.ROOT));
    }

    static Component name(Line line) {
        return line.type() == Item.CAR ? text(line.item()) : Materials.stack(line.item()).getHoverName();
    }

    static Component retryLabel(RewardReport report) {
        if (report.course() == null) return text("start");
        return text(report.mode() == Mode.SURVIVAL ? "survival_retry" : "practice_retry", report.course().code());
    }

    static Component next(RewardReport report) {
        if (report.mode() != Mode.SURVIVAL) return text("switch");
        if (report.course() == null) return text("start_hint");
        return text("new_run", report.course().code());
    }

    static String retry(RewardReport report) {
        return report.course() == null ? "challenge" : "challenge " + report.course().page() + " " + report.turns();
    }

    static boolean sameModel(ItemStack stack, RewardReport report) {
        var prize = Discovery.forStage(report.stage());
        return prize != null && !stack.isEmpty() && stack.is(Materials.stack(prize.ride.id).getItem());
    }

    static int sameModels(RewardReport report) {
        var inv = Minecraft.getInstance().player.getInventory();
        int n = 0;
        for (var stack : inv.getNonEquipmentItems()) if (sameModel(stack, report)) n += stack.getCount();
        var offhand = inv.getItem(Inventory.SLOT_OFFHAND);
        return n + (sameModel(offhand, report) ? offhand.getCount() : 0);
    }

    static boolean matches(ItemStack stack, RewardReport report) {
        if (!report.delivered(Item.BOX) || report.opened() || stack.isEmpty()
                || !stack.is(CASE)) return false;
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompoundOrEmpty("vroomkit");
        return report.box().toString().equals(tag.getStringOr("case", ""));
    }

    static int caseSlot(RewardReport report) {
        var inv = Minecraft.getInstance().player.getInventory();
        for (int slot = 0; slot < inv.getNonEquipmentItems().size(); slot++) {
            if (matches(inv.getItem(slot), report)) return slot;
        }
        return matches(inv.getItem(Inventory.SLOT_OFFHAND), report) ? Inventory.SLOT_OFFHAND : -1;
    }

    static Component location(RewardReport report) {
        if (!report.delivered(Item.BOX)) return text("case_waiting");
        if (report.opened()) return text("opened");
        int slot = caseSlot(report);
        if (slot < 0) return text("moved");
        if (slot == Inventory.SLOT_OFFHAND) return text("offhand");
        return slot < 9 ? text("hotbar", slot + 1) : text("bag", slot / 9, slot % 9 + 1);
    }
}
