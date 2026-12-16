package VroomKit.client;

import VroomKit.Handbook;
import VroomKit.challenge.Official;
import VroomKit.challenge.RewardReport;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import static VroomKit.client.Results.text;

/** Pick a named course without changing worlds, starting a run or needing to hold the guide yet. */
final class CoursePicker extends PanelScreen {
    private static final int PAGE = 4;
    private final Screen from;
    private final RewardReport recent;
    private int page;

    CoursePicker(Screen from, RewardReport recent) {
        super(text("choose"));
        this.from = from;
        this.recent = recent;
    }

    @Override protected void init() {
        size(422, 244);
        button("back", SitePreview.t("back"), left + 7, top + 5, 52, 19, false, this::onClose);
        int row = (h - 66) / Math.min(PAGE, Official.ALL.size() - page * PAGE);
        for (int i = page * PAGE; i < Math.min(Official.ALL.size(), (page + 1) * PAGE); i++) {
            var stage = Official.ALL.get(i);
            var label = Results.courseTitle(stage).copy();
            if (stage == recent.course()) label.append("    ").append(text("last"));
            button(stage.code(), label, left + 10, top + 36 + row * (i % PAGE), w - 20, row - 4, false,
                    () -> navigate("challenge " + stage.page() + " " + (stage == recent.course() ? recent.turns() : 0)));
        }
        if (page > 0) button("prev", Component.literal("◀"), left + 10, bottom - 27, 26, 20, false, () -> {
            page--;
            rebuildWidgets();
        });
        if ((page + 1) * PAGE < Official.ALL.size()) {
            button("next", Component.literal("▶"), right - 36, bottom - 27, 26, 20, false, () -> {
                page++;
                rebuildWidgets();
            });
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        frame(g);
        fit(g, title, left + w / 2, top + 14, w - 130, WHITE);
        fit(g, text(recent.mode() == Handbook.Mode.SURVIVAL ? "preview_prize" : "preview_practice"),
                left + w / 2, bottom - 17, w - 82, MINT);
        super.extractRenderState(g);
    }

    @Override public void onClose() { minecraft.gui.setScreen(from); }

    @Override public boolean keyPressed(KeyEvent event) {
        if (DriveKeys.HANDBOOK.matches(event)) {
            navigate("");
            return true;
        }
        return super.keyPressed(event);
    }
}
