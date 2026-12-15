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
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/** Render at the preview panel's resolution instead of enlarging a 16-pixel inventory icon. */
final class TurntableRenderer extends PictureInPictureRenderer<TurntableRenderer.View> {
    private static final int LIGHT = 0xF000F0, OVERLAY = OverlayTexture.NO_OVERLAY;

    @FunctionalInterface
    interface Scene {
        void draw(PoseStack pose, SubmitNodeCollector nodes);
    }

    record View(Scene scene, int x0, int y0, int x1, int y1, float scale, Matrix3x2fc pose)
            implements PictureInPictureRenderState {
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public ScreenRectangle bounds() {
            return PictureInPictureRenderState.getBounds(x0, y0, x1, y1, pose, scissorArea());
        }
    }

    static void extract(GuiGraphicsExtractor g, CarItemModel.Frame car, CarMesh ghost, WorkshopCamera camera,
                        int x0, int y0, int x1, int y1) {
        double yaw = Math.toRadians(camera.yaw()), pitch = Math.toRadians(camera.pitch());
        double depth = .5 * Math.abs(Math.sin(yaw)) + .30 * Math.abs(Math.cos(yaw));
        double height = .25 * Math.cos(pitch) + depth * Math.sin(pitch);
        float scale = (float) Math.min(350, (y1 - y0 - 4) / height) * camera.zoom();
        Scene scene = (pose, nodes) -> {
            pose.rotateDegrees(Axis.XP, camera.pitch());
            // Keep the key light above the roof as the camera approaches the overhead view.
            float lightAngle = Math.min(camera.pitch(), 22);
            pose.last().normal().rotateX((float) Math.toRadians(lightAngle - camera.pitch()));
            pose.rotateDegrees(Axis.YP, -camera.yaw());
            CarItemModel.draw(car, pose, nodes, LIGHT, OVERLAY, 0);
            if (ghost != null) {
                nodes.submitCustomGeometry(pose, RenderTypes.entityTranslucent(CarItemModel.WHITE),
                        (p, v) -> ghost.draw(p, v, LIGHT, OVERLAY, true));
            }
        };
        g.submitPictureInPictureRenderState(new View(scene, x0, y0, x1, y1, scale, new Matrix3x2f(g.pose())));
    }

    static void extract(GuiGraphicsExtractor g, ItemStack preview, int x0, int y0, int x1, int y1, float scale) {
        var game = Minecraft.getInstance();
        var item = new ItemStackRenderState();
        game.getItemModelResolver().updateForTopItem(item, preview, ItemDisplayContext.GUI, game.level, null, 0);
        Scene scene = (pose, nodes) -> item.submit(pose, nodes, LIGHT, OVERLAY, 0);
        g.submitPictureInPictureRenderState(new View(scene, x0, y0, x1, y1, scale, new Matrix3x2f(g.pose())));
    }

    @Override public Class<View> getRenderStateClass() { return View.class; }
    @Override protected String getTextureLabel() { return "vroomkit_turntable"; }
    @Override protected float getTranslateY(int height, int guiScale) { return height / 2f; }

    @Override
    protected void renderToTexture(View view, PoseStack pose, SubmitNodeCollector nodes) {
        pose.scale(1, -1, -1);
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
        view.scene().draw(pose, nodes);
    }
}
