package VroomKit.client;

import VroomKit.challenge.RewardReport;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;

/** Use the real inventory so space can be made without leaving the award flow. */
final class RewardInventory extends InventoryScreen {
    private final RewardReport report;

    RewardInventory(LocalPlayer player, RewardReport report) {
        super(player);
        this.report = report;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        for (var slot : menu.slots) {
            if (slot.container != minecraft.player.getInventory() || !Results.matches(slot.getItem(), report)) continue;
            int x = leftPos + slot.x, y = topPos + slot.y;
            g.outline(x - 2, y - 2, 20, 20, PanelScreen.INK);
            g.outline(x - 1, y - 1, 18, 18, 0xFFFFB000);
        }
        var label = report.delivered(RewardReport.Item.BOX) ? Results.location(report) : Results.text("space");
        int half = Math.min(width / 2, font.width(label) / 2 + 6);
        int y = Math.max(1, topPos - 20);
        g.fill(width / 2 - half, y, width / 2 + half, y + 16, PanelScreen.INK);
        g.text(font, label, (width - font.width(label)) / 2, y + 4, PanelScreen.GOLD, false);
    }

    @Override public void onClose() {
        super.onClose();
        if (minecraft.player != null && minecraft.hasSingleplayerServer()) {
            minecraft.player.connection.sendCommand("vroomkit rewards record " + report.id());
        }
    }
}
