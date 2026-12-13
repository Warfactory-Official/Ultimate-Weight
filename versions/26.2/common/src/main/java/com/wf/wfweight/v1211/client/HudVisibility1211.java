package com.wf.wfweight.v1211.client;

import net.minecraft.client.Minecraft;

final class HudVisibility1211 {
    private HudVisibility1211() {
    }

    static boolean hidden(Minecraft minecraft) {
        return minecraft.gui.hud.isHidden();
    }
}
