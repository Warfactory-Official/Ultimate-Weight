package com.wf.wfweight.forge;

import com.wf.wfweight.api.CompatPlugin;
import com.wf.wfweight.api.WeightCompatContext;
import com.wf.wfweight.api.WeightCompatPlugin;
import com.wf.wfweight.v1201.compat.CompatContext1201;


@CompatPlugin(requiredMods = "toolbelt")
public final class ToolBeltPlugin1201 implements WeightCompatPlugin {
    @Override
    public void register(WeightCompatContext context) {
        ((CompatContext1201) context).registerInventorySource(ToolBeltSupport1201::collectWorn);
    }
}
