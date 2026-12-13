package com.wf.wfweight.neoforge.attachment;

import com.wf.wfweight.UltimateWeightCommon;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

public final class WeightAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
        DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, UltimateWeightCommon.MOD_ID);

    public static final Supplier<AttachmentType<StaminaAttachmentData>> STAMINA =
        ATTACHMENT_TYPES.register(
            "stamina",
            () -> AttachmentType.builder(() -> StaminaAttachmentData.EMPTY)
                .serialize(new IAttachmentSerializer<StaminaAttachmentData>() {
                    @Override
                    public StaminaAttachmentData read(IAttachmentHolder holder, ValueInput input) {
                        return input.read(StaminaAttachmentData.MAP_CODEC).orElse(StaminaAttachmentData.EMPTY);
                    }

                    @Override
                    public boolean write(StaminaAttachmentData value, ValueOutput output) {
                        output.store(StaminaAttachmentData.MAP_CODEC, value);
                        return true;
                    }
                })
                .copyOnDeath()
                .build()
        );

    private WeightAttachments() {
    }
}
