package com.kingmod.fabric.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.kingmod.fabric.client.KingModClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Подменяет только отрисовку модели аватара. Сам игрок остаётся обычным Player:
 * сущность моба создаётся локально только как источник модели и не добавляется в мир.
 */
@Mixin(LivingEntityRenderer.class)
abstract class DisguiseRenderMixin {
    @Inject(method = "submit", at = @At("HEAD"), cancellable = true)
    private void kingmod$renderDisguise(LivingEntityRenderState state, PoseStack poseStack,
                                        SubmitNodeCollector collector, CameraRenderState camera,
                                        CallbackInfo ci) {
        if (!(state instanceof AvatarRenderState avatarState)) return;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;

        Entity playerEntity = minecraft.level.getEntity(avatarState.id);
        if (!(playerEntity instanceof Player player)) return;

        int disguise = KingModClient.disguiseType(player.getUUID());
        if (disguise == 0) return;

        Entity mobModelSource = (disguise == 1 ? EntityTypes.CHICKEN : EntityTypes.ZOMBIE)
                .create(minecraft.level, EntitySpawnReason.LOAD);
        if (mobModelSource == null) return;

        mobModelSource.setPos(player.getX(), player.getY(), player.getZ());
        mobModelSource.setYRot(player.getYRot());
        mobModelSource.setXRot(player.getXRot());
        if (mobModelSource instanceof LivingEntity mobLiving) {
            mobLiving.setYBodyRot(player.getYRot());
            mobLiving.setYHeadRot(player.getYRot());
        }

        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        EntityRenderState mobState = dispatcher.extractEntity(mobModelSource, 0.0F);
        if (mobState instanceof LivingEntityRenderState livingState) {
            livingState.ageInTicks = state.ageInTicks;
            livingState.bodyRot = state.bodyRot;
            livingState.xRot = state.xRot;
            livingState.yRot = state.yRot;
            livingState.walkAnimationPos = state.walkAnimationPos;
            livingState.walkAnimationSpeed = state.walkAnimationSpeed;
            livingState.lightCoords = state.lightCoords;
            livingState.hasRedOverlay = state.hasRedOverlay;
        }

        EntityRenderer renderer = dispatcher.getRenderer(mobState);
        renderer.submit(mobState, poseStack, collector, camera);
        ci.cancel();
    }
}
