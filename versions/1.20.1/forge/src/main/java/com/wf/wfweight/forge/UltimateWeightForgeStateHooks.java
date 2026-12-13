package com.wf.wfweight.forge;

import com.wf.wfweight.core.StaminaState;
import com.wf.wfweight.core.WeightSnapshot;
import com.wf.wfweight.forge.capability.UltimateWeightCapabilities1201;
import com.wf.wfweight.v1201.UltimateWeight1201;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public final class UltimateWeightForgeStateHooks implements UltimateWeight1201.PlayerStateListener {
    @Override
    public void onSnapshot(ServerPlayer player, WeightSnapshot snapshot, boolean effectImmune) {
        UltimateWeightCapabilities1201.update(player, snapshot, effectImmune);
    }

    @Override
    public void onClone(Player original, Player clone) {
        UltimateWeightCapabilities1201.copy(original, clone);
    }

    @Override
    public void onPlayerLeave(ServerPlayer player) {
    }

    @Override
    public void onStamina(ServerPlayer player, StaminaState state) {
        UltimateWeightCapabilities1201.updateStamina(player, state.currentStamina(), state.maxStamina(), state.staminaEnabled(), state.exhausted());
    }

    @Override
    public StaminaState loadStamina(Player player) {
        var data = UltimateWeightCapabilities1201.get(player);
        if (data == null) {
            return null;
        }
        return new StaminaState(
            data.getCurrentStamina(),
            data.getMaxStamina(),
            data.isStaminaEnabled(),
            data.isExhausted()
        );
    }
}
