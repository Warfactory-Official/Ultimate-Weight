package com.wf.wfweight.core;

public final class StaminaState {
    private final double currentStamina;
    private final double maxStamina;
    private final boolean staminaEnabled;
    private final boolean exhausted;

    public StaminaState(double currentStamina, double maxStamina, boolean staminaEnabled, boolean exhausted) {
        this.currentStamina = currentStamina;
        this.maxStamina = maxStamina;
        this.staminaEnabled = staminaEnabled;
        this.exhausted = exhausted;
    }

    public double currentStamina() {
        return currentStamina;
    }

    public double maxStamina() {
        return maxStamina;
    }

    public boolean staminaEnabled() {
        return staminaEnabled;
    }

    public boolean exhausted() {
        return exhausted;
    }
}
