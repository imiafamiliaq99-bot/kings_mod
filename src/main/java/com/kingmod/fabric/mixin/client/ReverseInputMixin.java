package com.kingmod.fabric.mixin.client;

import com.kingmod.fabric.client.KingModClient;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** «День наоборот»: вперёд меняется с назад, влево — с вправо. Прыжок и присед не трогаем. */
@Mixin(KeyboardInput.class)
abstract class ReverseInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void kingmod$reverse(CallbackInfo ci) {
        if (!KingModClient.reversed()) return;
        Input k = keyPresses;
        keyPresses = new Input(k.backward(), k.forward(), k.right(), k.left(), k.jump(), k.shift(), k.sprint());
        moveVector = new Vec2(-moveVector.x, -moveVector.y);
    }
}
