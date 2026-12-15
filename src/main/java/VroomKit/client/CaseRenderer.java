package VroomKit.client;

import VroomKit.VroomKitMod;
import VroomKit.garage.SceneBlock;
import VroomKit.garage.SceneMarker;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.RegisterEvent;

/** The case renders a read-only view. It has no inventory, copied car or controllable entity. */
final class CaseRenderer implements BlockEntityRenderer<SceneMarker, CaseRenderer.View> {
    private static final CarMesh GLASS = CarMesh.window();
    private final ItemModelResolver resolver;
    private final Font font;

    static final class View extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        Direction facing;
        String title, spine, credit;
    }

    static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER,
                Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, SceneBlock.MARKER_ID),
                () -> (BlockEntityRendererProvider<SceneMarker, View>) CaseRenderer::new);
    }

    private CaseRenderer(BlockEntityRendererProvider.Context context) {
        resolver = context.itemModelResolver();
        font = context.font();
    }

    @Override public View createRenderState() { return new View(); }

    @Override
    public void extractRenderState(SceneMarker marker, View view, float partial, Vec3 camera,
                                   ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(marker, view, partial, camera, overlay);
        view.item.clear();
        if (marker.model().isEmpty()) return;
        view.facing = marker.getBlockState().getValue(SceneBlock.FACING);
        view.title = marker.title() + "  #" + marker.code();
        view.spine = Component.translatable("vroomkit.garage.series." + marker.series()).getString()
                + "  /  " + marker.title();
        view.credit = marker.author().isEmpty() ? view.title : marker.title() + "  /  " + marker.author();
        resolver.updateForTopItem(view.item, marker.model(), ItemDisplayContext.FIXED, marker.getLevel(), null, 0);
    }

    @Override
    public void submit(View view, PoseStack pose, SubmitNodeCollector nodes, CameraRenderState camera) {
        if (view.item.isEmpty()) return;
        pose.pushPose();
        pose.translate(.5f, 0, .5f);
        pose.rotateDegrees(Axis.YP, -view.facing.toYRot());
        pose.pushPose();
        pose.translate(0, .33f, 0);
        pose.rotateDegrees(Axis.YP, -16);
        pose.scale(1.35f, 1.35f, 1.35f);
        view.item.submit(pose, nodes, view.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
        nodes.submitCustomGeometry(pose, RenderTypes.entityTranslucent(CarItemModel.WHITE),
                (p, v) -> GLASS.draw(p, v, view.lightCoords, OverlayTexture.NO_OVERLAY, true));
        for (int i = 0; i < 4; i++) {
            boolean side = (i & 1) != 0;
            var line = Component.literal(side ? view.spine : i == 0 ? view.title : view.credit).getVisualOrderText();
            float width = font.width(line);
            float scale = Math.min(.011f, (side ? .64f : .81f) / Math.max(1, width));
            pose.pushPose();
            pose.translate(0, .078f, side ? .470f : .376f);
            pose.scale(scale, -scale, scale);
            nodes.submitText(pose, -width / 2, -4, line, false, Font.DisplayMode.POLYGON_OFFSET,
                    view.lightCoords, side ? 0xFFFFCE60 : 0xFFE1FFF7, 0, 0);
            pose.popPose();
            pose.rotateDegrees(Axis.YP, 90);
        }
        pose.popPose();
    }
}
