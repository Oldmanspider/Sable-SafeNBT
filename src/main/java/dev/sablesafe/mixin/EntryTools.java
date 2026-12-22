package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.tool.BlueprintToolFile;
import dev.rew1nd.sableschematicapi.blueprint.tool.BlueprintToolResult;
import dev.rew1nd.sableschematicapi.blueprint.tool.BlueprintToolService;
import dev.sablesafe.Guard;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlueprintToolService.class, remap = false)
abstract class EntryTools {
    @Inject(method = "save", cancellable = true, at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;isEmpty()Z"))
    private static void sableSafe$save(CallbackInfoReturnable<BlueprintToolResult> cir,
            @Local(argsOnly = true) ServerLevel level, @Local SableBlueprint blueprint) {
        String error = Guard.check(level, blueprint, true);
        if (error != null) cir.setReturnValue(BlueprintToolResult.failure(error));
    }

    @Inject(method = "saveSelectionToBytes", cancellable = true, at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;isEmpty()Z"))
    private static void sableSafe$saveSelection(CallbackInfoReturnable<BlueprintToolFile> cir,
            @Local(argsOnly = true) ServerLevel level, @Local SableBlueprint blueprint) {
        String error = Guard.check(level, blueprint, true);
        if (error != null) cir.setReturnValue(BlueprintToolFile.failure(error));
    }
}
