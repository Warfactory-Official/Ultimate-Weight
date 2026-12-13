package com.wf.wfweight.mixin;

import com.wf.wfweight.v1211.client.UltimateWeightClientState1211;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    private static final double EPSILON = 0.000001D;

    @Inject(method = "aiStep()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/ClientInput;tick()V", shift = At.Shift.AFTER))
    private void ultimateweight$clampMovementInput(CallbackInfo ci) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        ClientInput input = player.input;
        if (input == null) {
            return;
        }

        Input keys = input.keyPresses;
        boolean frozen = UltimateWeightClientState1211.latest().speedMultiplier() <= EPSILON;
        boolean noJump = UltimateWeightClientState1211.latest().jumpMultiplier() <= EPSILON;
        if (frozen) {
            ((ClientInputAccessor) input).ultimateweight$setMoveVector(Vec2.ZERO);
            player.setDeltaMovement(0.0D, player.getDeltaMovement().y, 0.0D);
            if (player.isSprinting()) {
                player.setSprinting(false);
            }
        }
        if (frozen || noJump) {
            input.keyPresses = new Input(
                !frozen && keys.forward(),
                !frozen && keys.backward(),
                !frozen && keys.left(),
                !frozen && keys.right(),
                !noJump && keys.jump(),
                keys.shift(),
                keys.sprint()
            );
        }
    }

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void ultimateweight$stopSprintWhileExhausted(CallbackInfo ci) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        if (player.isSprinting() && UltimateWeightClientState1211.isExhausted()) {
            player.setSprinting(false);
        }
        if (UltimateWeightClientState1211.latest().speedMultiplier() <= EPSILON) {
            player.setDeltaMovement(0.0D, player.getDeltaMovement().y, 0.0D);
        }
    }
}
