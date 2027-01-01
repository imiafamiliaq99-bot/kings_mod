package com.kingmod.fabric.mixin;

import com.kingmod.fabric.KingMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Блокирует добавление новых запрещённых существ; загрузка уже сохранённых мобов не затрагивается. */
@Mixin(ServerLevel.class)
abstract class RoyalSpawnMixin {
    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void kingmod$checkRoyalSpawnBan(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (KingMod.isRoyalSpawnBlocked(entity)) cir.setReturnValue(false);
    }
}
