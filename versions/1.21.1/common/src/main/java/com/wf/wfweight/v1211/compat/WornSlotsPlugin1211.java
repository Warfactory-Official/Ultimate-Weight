package com.wf.wfweight.v1211.compat;

import com.wf.wfweight.api.CompatPlugin;
import com.wf.wfweight.api.WeightCompatContext;
import com.wf.wfweight.api.WeightCompatPlugin;

/**
 * Adds worn backpacks/curios to the weighed inventory. Active when either Curios (extra equip slots)
 * or Traveler's Backpack (worn in its own handler) is present, since both put items on the player
 * that the vanilla inventory enumeration misses. Contents: loader's nested weight provider.
 */
@CompatPlugin(anyOf = {"curios", "travelersbackpack"})
public final class WornSlotsPlugin1211 implements WeightCompatPlugin {
    @Override
    public void register(WeightCompatContext context) {
        ((CompatContext1211) context).registerInventorySource(BackpackSupport1211::collectWorn);
    }
}
