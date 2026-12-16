package VroomKit.client;

import VroomKit.challenge.RewardReport;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;

/** Use the real inventory so space can be made without leaving the award flow. */
final class RewardInventory extends InventoryScreen {
    private final RewardReport report;

    RewardInventory(LocalPlayer player, RewardReport report) {
        super(player);
        this.report = report;
    }

    @Override protected void init() {
        super.init();
        addRenderableWidget(Button.builder(Results.text("home"), button -> home()).bounds(5, 4, 51, 18).build());
    }

    @Override public void containerTick() {
        if (!minecraft.player.hasInfiniteMaterials()) super.containerTick();
        else {
            // Vanilla switches to the creative catalog here. Keep showing the actual slot and the way back.
            for (var child : children()) if (child instanceof RecipeBookComponent<?> recipes) recipes.tick();
        }
    }

    private void home() {
        super.onClose();
        if (minecraft.player != null && minecraft.hasSingleplayerServer()) minecraft.player.connection.sendCommand("vroomkit");
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (super.keyPressed(event)) return true;
        if (!DriveKeys.HANDBOOK.matches(event)) return false;
        home();
        return true;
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
        if (report.delivered(RewardReport.Item.RIDE)) {
            label = Results.text(Results.caseSlot(report) < 0 ? "ride_moved" : "ride_highlight");
        }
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
