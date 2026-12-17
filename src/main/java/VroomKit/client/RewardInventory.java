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

    private final boolean models, fromHome;

    RewardInventory(LocalPlayer player, RewardReport report, boolean models, boolean fromHome) {
        super(player);
        this.report = report;
        this.models = models;
        this.fromHome = fromHome;
    }

    @Override protected void init() {
        super.init();
        if (!fromHome) {
            addRenderableWidget(Button.builder(Results.text("back"), button -> onClose()).bounds(5, 4, 51, 18).build());
        }
        addRenderableWidget(Button.builder(Results.text("home"), button -> home()).bounds(width - 56, 4, 51, 18).build());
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
            if (slot.container != minecraft.player.getInventory()) continue;
            var stack = slot.getItem();
            if (!(models ? Results.sameModel(stack, report) : Results.matches(stack, report))) continue;
            int x = leftPos + slot.x, y = topPos + slot.y;
            g.outline(x - 2, y - 2, 20, 20, PanelScreen.INK);
            g.outline(x - 1, y - 1, 18, 18, 0xFFFFB000);
        }
        var label = report.delivered(RewardReport.Item.BOX) ? Results.location(report) : Results.text("space");
        if (models) label = Results.text("same_highlight", Results.giftName(report), Results.sameModels(report));
        int span = Math.min(width - 124, font.width(label) + 12);
        int y = 5;
        g.fill((width - span) / 2, y, (width + span) / 2, y + 16, PanelScreen.INK);
        float scale = Math.min(1, (span - 8f) / Math.max(1, font.width(label)));
        g.pose().pushMatrix();
        g.pose().translate(width / 2f - font.width(label) * scale / 2, y + 8 - 4 * scale).scale(scale);
        g.text(font, label, 0, 0, PanelScreen.GOLD, false);
        g.pose().popMatrix();
    }

    @Override public void onClose() {
        if (fromHome) {
            home();
            return;
        }
        super.onClose();
        if (minecraft.player != null && minecraft.hasSingleplayerServer()) {
            minecraft.player.connection.sendCommand("vroomkit rewards record " + report.id());
        }
    }
}
