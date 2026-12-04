package com.wf.wfweight.forge;

import com.wf.wfweight.api.CompatPlugin;
import com.wf.wfweight.api.WeightCompatContext;
import com.wf.wfweight.api.WeightCompatPlugin;
import com.wf.wfweight.v1201.compat.CompatContext1201;

/**
 * Marks Sophisticated/Traveler's backpacks as dynamic containers so their weight is not frozen by
 * the item-tag cache and a single inventory-slot delta is not trusted for them - their contents are
 * capability/save-data backed and can change without the held stack's tag changing.
 */
@CompatPlugin(anyOf = {"sophisticatedbackpacks", "travelersbackpack"})
public final class DynamicBackpackPlugin1201 implements WeightCompatPlugin {
    @Override
    public void register(WeightCompatContext context) {
        ((CompatContext1201) context).markDynamicContainer(BackpackSupport1201::isBackpack);
    }
}
