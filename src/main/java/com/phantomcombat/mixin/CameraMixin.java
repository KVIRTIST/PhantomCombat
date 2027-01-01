package com.phantomcombat.mixin;

import com.phantomcombat.client.PhantomCombatClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow public abstract Vec3d getPos();
    @Shadow public abstract float getYaw();
    @Shadow public abstract float getPitch();
    @Shadow public abstract void setPos(double x, double y, double z);
    @Shadow public abstract void setRotation(float yaw, float pitch);

    @Inject(method = "update", at = @At("TAIL"))
    private void phantomcombat$applySideBattleCamera(BlockView area, Entity focusedEntity,
            boolean thirdPerson, boolean inverseView, float tickDelta, CallbackInfo ci) {
        if (!PhantomCombatClient.isInBattle() || !thirdPerson || !(focusedEntity instanceof ClientPlayerEntity player)) {
            return;
        }

        float blend = PhantomCombatClient.getCameraBlend();
        if (blend <= 0.0F) return;

        double yawRad = Math.toRadians(player.getYaw(tickDelta));
        double forwardX = -Math.sin(yawRad);
        double forwardZ = Math.cos(yawRad);
        double rightX = Math.cos(yawRad);
        double rightZ = Math.sin(yawRad);

        // Frame the player and the space in front of them from a raised, side-on JRPG angle.
        double focusX = player.getX() + forwardX * 2.2;
        double focusY = player.getY() + 1.1;
        double focusZ = player.getZ() + forwardZ * 2.2;
        double targetX = focusX + rightX * 6.0 - forwardX * 1.5;
        double targetY = focusY + 3.0;
        double targetZ = focusZ + rightZ * 6.0 - forwardZ * 1.5;

        Vec3d target = new Vec3d(targetX, targetY, targetZ);
        Vec3d current = getPos();
        Vec3d blended = current.lerp(target, blend);
        setPos(blended.x, blended.y, blended.z);

        double dx = focusX - blended.x;
        double dy = focusY - blended.y;
        double dz = focusZ - blended.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float targetYaw = (float) (MathHelper.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float targetPitch = (float) (-(MathHelper.atan2(dy, horizontal) * (180.0 / Math.PI)));
        setRotation(MathHelper.lerpAngleDegrees(blend, getYaw(), targetYaw),
                MathHelper.lerp(blend, getPitch(), targetPitch));
    }
}