package com.wf.wfweight.lexforge;

import com.wf.wfweight.api.CompatPlugin;
import com.wf.wfweight.api.WeightCompatContext;
import com.wf.wfweight.api.WeightCompatPlugin;
import com.wf.wfweight.v1211.compat.CompatContext1211;

/**
 * Adds worn backpacks/curios to the weighed inventory. Active when either Curios or Traveler's
 * Backpack is present. Contents are weighed by {@link ForgeNestedWeightProvider1211} through the
 * Forge item-handler capability.
 */
@CompatPlugin(anyOf = {"curios", "travelersbackpack"})
public final class WornSlotsPlugin1211 implements WeightCompatPlugin {
    @Override
    public void register(WeightCompatContext context) {
        ((CompatContext1211) context).registerInventorySource(BackpackSupport1211::collectWorn);
    }
}
