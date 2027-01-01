package com.kingmod.fabric.mixin;

import com.kingmod.fabric.RideRules;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Обычная игра запрещает садиться на игроков, потому что игрок не сериализуется. */
@Mixin(Entity.class)
abstract class RidePlayerMixin {
    @Redirect(method = "startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/EntityType;canSerialize()Z"))
    private boolean kingmod$allowRoyalRide(EntityType<?> type, Entity vehicle, boolean force, boolean sendEvent) {
        return type.canSerialize() || RideRules.allowed((Entity) (Object) this, vehicle);
    }
}
