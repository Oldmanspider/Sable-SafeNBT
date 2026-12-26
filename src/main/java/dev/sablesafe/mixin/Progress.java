package dev.sablesafe.mixin;

import dev.rew1nd.sableschematicapi.survival.BlueprintBuildProgress;
import dev.sablesafe.BuildCheckpoint;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlueprintBuildProgress.class, remap = false)
abstract class Progress implements BuildCheckpoint.Owner {
    @Unique private final BuildCheckpoint sableSafe$checkpoint = new BuildCheckpoint();

    public BuildCheckpoint sableSafe$checkpoint() { return sableSafe$checkpoint; }

    @Inject(method = "save", at = @At("RETURN"))
    private void sableSafe$save(CallbackInfoReturnable<CompoundTag> cir) {
        sableSafe$checkpoint.save(cir.getReturnValue());
    }

    @Inject(method = "load", at = @At("RETURN"))
    private static void sableSafe$load(CompoundTag tag, CallbackInfoReturnable<BlueprintBuildProgress> cir) {
        BuildCheckpoint.of(cir.getReturnValue()).load(tag);
    }

    @Inject(method = "markBlockSkipped", at = @At("RETURN"))
    private void sableSafe$skipped(CallbackInfo ci) { sableSafe$checkpoint.skipsChanged(); }
}
