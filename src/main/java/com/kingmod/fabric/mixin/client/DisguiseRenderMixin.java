package com.kingmod.fabric.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.kingmod.fabric.client.KingModClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.ChickenRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.ZombieRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.animal.chicken.ChickenVariants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Подменяет только модель в клиентском конвейере отрисовки аватара.
 * Состояние модели создаётся напрямую: временные сущности не создаются,
 * не получают ID и никогда не добавляются в игровой мир.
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

        var playerEntity = minecraft.level.getEntity(avatarState.id);
        if (!(playerEntity instanceof Player)) return;

        int disguise = KingModClient.disguiseType(((Player) playerEntity).getUUID());
        if (disguise == 0) return;

        EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
        LivingEntityRenderState disguiseState;

        if (disguise == 1) {
            ChickenRenderState chickenState = new ChickenRenderState();
            kingmod$copyLivingState(state, chickenState, EntityTypes.CHICKEN);
            chickenState.variant = minecraft.level.registryAccess()
                    .lookupOrThrow(Registries.CHICKEN_VARIANT)
                    .getOrThrow(ChickenVariants.DEFAULT)
                    .value();
            chickenState.flap = state.ageInTicks * 0.1F;
            chickenState.flapSpeed = Math.min(1.0F, Math.max(0.0F, state.walkAnimationSpeed));
            disguiseState = chickenState;
        } else if (disguise == 2) {
            ZombieRenderState zombieState = new ZombieRenderState();
            kingmod$copyLivingState(state, zombieState, EntityTypes.ZOMBIE);
            zombieState.isAggressive = false;
            zombieState.isConverting = false;
            disguiseState = zombieState;
        } else {
            return;
        }

        EntityRenderer renderer = dispatcher.getRenderer(disguiseState);
        renderer.submit(disguiseState, poseStack, collector, camera);
        ci.cancel();
    }

    private static void kingmod$copyLivingState(LivingEntityRenderState source,
                                                 LivingEntityRenderState target,
                                                 net.minecraft.world.entity.EntityType<?> type) {
        target.entityType = type;
        target.x = source.x;
        target.y = source.y;
        target.z = source.z;
        target.ageInTicks = source.ageInTicks;
        target.boundingBoxWidth = source.boundingBoxWidth;
        target.boundingBoxHeight = source.boundingBoxHeight;
        target.eyeHeight = source.eyeHeight;
        target.distanceToCameraSq = source.distanceToCameraSq;
        target.isInvisible = source.isInvisible;
        target.isDiscrete = source.isDiscrete;
        // Превращение визуальное: не показываем огонь от состояния моба.
        target.displayFireAnimation = false;
        target.lightCoords = source.lightCoords;
        target.outlineColor = source.outlineColor;
        target.bodyRot = source.bodyRot;
        target.xRot = source.xRot;
        target.yRot = source.yRot;
        target.walkAnimationPos = source.walkAnimationPos;
        target.walkAnimationSpeed = source.walkAnimationSpeed;
        target.scale = source.scale;
        target.ageScale = source.ageScale;
        target.deathTime = source.deathTime;
        target.hasRedOverlay = source.hasRedOverlay;
        target.isAutoSpinAttack = source.isAutoSpinAttack;
        target.isFullyFrozen = source.isFullyFrozen;
        target.isInvisibleToPlayer = source.isInvisibleToPlayer;
        target.isInWater = source.isInWater;
        target.isUpsideDown = source.isUpsideDown;
        target.isBaby = false;
        target.pose = source.pose;
        target.shadowRadius = source.shadowRadius;
    }
}
