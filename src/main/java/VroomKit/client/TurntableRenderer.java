package VroomKit.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/** Render at the preview panel's resolution instead of enlarging a 16-pixel inventory icon. */
final class TurntableRenderer extends PictureInPictureRenderer<TurntableRenderer.View> {
    record View(ItemStackRenderState item, int x0, int y0, int x1, int y1, float scale, float tilt, Matrix3x2fc pose)
            implements PictureInPictureRenderState {
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public ScreenRectangle bounds() {
            return PictureInPictureRenderState.getBounds(x0, y0, x1, y1, pose, scissorArea());
        }
    }

    static void extract(GuiGraphicsExtractor g, ItemStack preview, WorkshopCamera camera) {
        extract(g, preview, 12, 34, 207, 165, 179.2f * camera.zoom(), camera.pitch() - 24);
    }

    static void extract(GuiGraphicsExtractor g, ItemStack preview, int x0, int y0, int x1, int y1, float scale) {
        extract(g, preview, x0, y0, x1, y1, scale, 0);
    }

    private static void extract(GuiGraphicsExtractor g, ItemStack preview, int x0, int y0, int x1, int y1,
                                float scale, float tilt) {
        var game = Minecraft.getInstance();
        var item = new ItemStackRenderState();
        game.getItemModelResolver().updateForTopItem(item, preview, ItemDisplayContext.GUI, game.level, null, 0);
        g.submitPictureInPictureRenderState(new View(item, x0, y0, x1, y1, scale, tilt, new Matrix3x2f(g.pose())));
    }

    @Override public Class<View> getRenderStateClass() { return View.class; }
    @Override protected String getTextureLabel() { return "vroomkit_turntable"; }
    @Override protected float getTranslateY(int height, int guiScale) { return height / 2f; }

    @Override
    protected void renderToTexture(View view, PoseStack pose, SubmitNodeCollector nodes) {
        pose.scale(1, -1, -1);
        pose.rotateDegrees(Axis.XP, view.tilt());
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
        view.item().submit(pose, nodes, 0xF000F0, OverlayTexture.NO_OVERLAY, 0);
    }
}
