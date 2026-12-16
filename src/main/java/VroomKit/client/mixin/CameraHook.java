package VroomKit.client.mixin;

import VroomKit.client.DriveClient;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraHook {
    @Shadow private boolean detached;
    @Shadow protected abstract void setPosition(Vec3 position);
    @Shadow protected abstract void setRotation(float yaw, float pitch, float roll);

    // The angle event alone cannot move the camera. Finish alignment before vanilla builds the frustum.
    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void vroomkit$align(float partialTicks, CallbackInfo callback) {
        var pose = DriveClient.camera(partialTicks);
        if (pose == null) return;
        detached = DriveClient.seatedView();
        setRotation(pose.yaw(), pose.pitch(), DriveClient.bank(partialTicks));
        setPosition(pose.position());
    }
}
