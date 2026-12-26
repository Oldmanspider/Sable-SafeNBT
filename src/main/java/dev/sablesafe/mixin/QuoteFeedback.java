package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.rew1nd.sableschematicapi.survival.filmprinter.BlueprintMaterialQuoteCompiler;
import dev.sablesafe.Guard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BlueprintMaterialQuoteCompiler.class, remap = false)
abstract class QuoteFeedback {
    @WrapOperation(method = "step", require = 2, at = @At(value = "INVOKE",
            target = "Ljava/lang/RuntimeException;getMessage()Ljava/lang/String;"))
    private String sableSafe$reason(RuntimeException e, Operation<String> original) {
        return Guard.rejection(e);
    }
}
