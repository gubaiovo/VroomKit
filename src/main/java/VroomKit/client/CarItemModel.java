package VroomKit.client;

import VroomKit.VroomKitMod;
import VroomKit.motion.Chassis;
import VroomKit.motion.Tires;
import VroomKit.motion.Tuning;
import VroomKit.workshop.Appearance;
import VroomKit.workshop.Shell;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.MapCodec;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** One combined shell per appearance, plus four independently rotated copies of one wheel. */
final class CarItemModel implements ItemModel, SpecialModelRenderer<CarItemModel.Frame> {
    static final Identifier WHITE = Identifier.withDefaultNamespace("textures/block/white_concrete.png");
    private static final Map<Display.ItemDisplay, Travel> TRAVEL = new WeakHashMap<>();
    private static final LinkedHashMap<Geometry, CarMesh> BODIES = new LinkedHashMap<>(16, .75f, true);
    private static final Map<CustomData, Appearance> LOOKS = new WeakHashMap<>();
    private static final CarMesh ROAD = CarMesh.wheel(false);
    private static final CarMesh TREAD = CarMesh.wheel(true);
    private final Matrix4fc transform;
    private final Vector3fc[] extents;

    record Geometry(Shell body, String paint, Tuning.Spring spring) {}
    record Frame(CarMesh body, CarMesh wheel, float spin, boolean gui, int angle) {
        Frame(Appearance look, float spin, boolean gui) {
            this(mesh(look), look.tires() == Tires.TREAD ? TREAD : ROAD, spin, gui, look.angle());
        }
    }

    static Frame workshop(Shell shell, String paint, Tires tires, int layer) {
        return workshop(shell, paint, Tuning.standard(shell.board(), tires), layer);
    }

    static Frame workshop(Shell shell, String paint, Tuning tuning, int layer) {
        int through = layer == WorkshopPlan.AUTO ? Shell.LAYERS - 1 : layer;
        return new Frame(CarMesh.body(shell, paint, through, true, tuning.spring()),
                tuning.tires() == Tires.TREAD ? TREAD : ROAD, 0, false, 0);
    }

    private record Travel(Vec3 position, float angle) {}

    private CarItemModel(Matrix4fc transform) {
        this.transform = transform;
        var bounds = new java.util.ArrayList<Vector3fc>();
        getExtents(bounds::add);
        extents = bounds.toArray(Vector3fc[]::new);
    }

    static void register(RegisterEvent event) {
        event.register(ClientRegistries.ITEM_MODEL_TYPE,
                Identifier.fromNamespaceAndPath(VroomKitMod.MOD_ID, "assembled"), () -> Definition.CODEC);
    }

    record Definition() implements ItemModel.Unbaked {
        static final MapCodec<Definition> CODEC = MapCodec.unit(new Definition());

        @Override public MapCodec<Definition> type() { return CODEC; }
        @Override public void resolveDependencies(ResolvableModel.Resolver resolver) {}

        @Override
        public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transform) {
            return new CarItemModel(transform);
        }
    }

    static void clear() {
        BODIES.clear();
        TRAVEL.clear();
        LOOKS.clear();
    }

    private static Appearance appearance(ItemStack stack) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        return LOOKS.computeIfAbsent(data, unused -> Appearance.read(stack));
    }

    private static CarMesh mesh(Appearance appearance) {
        var key = new Geometry(appearance.body(), appearance.paint(), appearance.tuning().spring());
        var result = BODIES.computeIfAbsent(key, k -> CarMesh.body(k.body(), k.paint(), Shell.LAYERS - 1, false, k.spring()));
        if (BODIES.size() > 48) BODIES.pollFirstEntry();
        return result;
    }

    private static float spin(ItemOwner owner) {
        if (!(owner instanceof Display.ItemDisplay car)) return 0;
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        var position = car.getPosition(partial);
        var old = TRAVEL.get(car);
        float angle = old == null ? 0 : old.angle();
        if (old != null && old.position().distanceToSqr(position) < 1) {
            double yaw = Math.toRadians(car.getYRot(partial) - 180);
            var delta = position.subtract(old.position());
            angle -= (float) ((delta.x * Math.cos(yaw) + delta.z * Math.sin(yaw)) / CarMesh.RADIUS);
            angle %= (float) (2 * Math.PI);
        }
        TRAVEL.put(car, new Travel(position, angle));
        return angle;
    }

    @Override
    public void update(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver,
                       ItemDisplayContext context, ClientLevel level, ItemOwner owner, int seed) {
        var look = appearance(stack);
        var frame = new Frame(look, spin(owner), context == ItemDisplayContext.GUI);
        output.appendModelIdentityElement(this);
        output.appendModelIdentityElement(frame);
        var layer = output.newLayer();
        layer.setLocalTransform(transform);
        layer.setUsesBlockLight(true);
        layer.setExtents(() -> extents);
        layer.setupSpecialModel(this, frame);
    }

    @Override
    public Frame extractArgument(ItemStack stack) {
        var look = appearance(stack);
        return new Frame(look, 0, false);
    }

    @Override
    public void getExtents(Consumer<Vector3fc> output) {
        for (float x : new float[]{.1875f, .8125f}) {
            for (float y : new float[]{.357f, .643f}) {
                for (float z : new float[]{.35f, .65f}) output.accept(new Vector3f(x, y, z));
            }
        }
    }

    @Override
    public void submit(Frame frame, PoseStack pose, SubmitNodeCollector nodes, int light, int overlay,
                       boolean foil, int outline) {
        if (frame == null) return;
        pose.pushPose();
        pose.translate(.5f, .5f, .5f);
        if (frame.gui()) {
            pose.rotateDegrees(Axis.XP, 24);
            pose.rotateDegrees(Axis.YP, -frame.angle());
            float scale = frame.body().board == Tuning.Board.LONG ? 1.31f : 1.54f;
            pose.scale(scale, scale, scale);
        }
        draw(frame, pose, nodes, light, overlay, outline);
        pose.popPose();
    }

    static void draw(Frame frame, PoseStack pose, SubmitNodeCollector nodes, int light, int overlay, int outline) {
        var solid = RenderTypes.entitySolid(WHITE);
        int lit = outline == 0 ? light : 0xF000F0;
        nodes.submitCustomGeometry(pose, solid, (p, v) -> frame.body().draw(p, v, lit, overlay, false));
        nodes.submitCustomGeometry(pose, RenderTypes.entityTranslucent(WHITE),
                (p, v) -> frame.body().draw(p, v, lit, overlay, true));
        for (int front = -1; front <= 1; front += 2) {
            for (int side = -1; side <= 1; side += 2) {
                pose.pushPose();
                pose.translate(frame.body().wheelX(front), frame.body().wheelY(), side * Chassis.HALF_TRACK);
                pose.rotate(Axis.ZP, frame.spin());
                nodes.submitCustomGeometry(pose, solid, (p, v) -> frame.wheel().draw(p, v, lit, overlay, false));
                pose.popPose();
            }
        }
    }
}
