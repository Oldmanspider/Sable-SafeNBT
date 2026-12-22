package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.BlueprintTableBlockEntity;
import dev.sablesafe.EntryUploadContext;
import dev.sablesafe.Guard;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlueprintTableBlockEntity.class, remap = false)
abstract class EntryTable {
    @Inject(method = "uploadBlueprint", cancellable = true, at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/api/blueprint/survival/BlueprintSummary;of(Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;)Ldev/rew1nd/sableschematicapi/api/blueprint/survival/BlueprintSummary;"))
    private void sableSafe$table(CallbackInfoReturnable<Boolean> cir, @Local SableBlueprint blueprint) {
        if (((BlueprintTableBlockEntity) (Object) this).getLevel() instanceof ServerLevel level) {
            String error = Guard.check(level, blueprint, true);
            if (error != null) {
                EntryUploadContext.rejectTable(error);
                cir.setReturnValue(false);
            }
        }
    }
}
