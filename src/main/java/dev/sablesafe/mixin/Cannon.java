package dev.sablesafe.mixin;

import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBuildStatus;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.BlueprintCannonBlockEntity;
import dev.rew1nd.sableschematicapi.survival.BudgetLine;
import dev.sablesafe.Guard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.List;
import java.util.Optional;

@Mixin(value = BlueprintCannonBlockEntity.class, remap = false)
abstract class Cannon {
    @Shadow private List<BudgetLine> estimatedBudget;
    @Shadow private boolean active;
    @Shadow protected abstract void updateLastResult(BlueprintBuildStatus status, String message, String missing, int count);
    @Unique private String sableSafe$error;

    // All four callers (preview, clipboard, start, skip) already handle empty results.
    @Inject(method = "resolveBlueprint", at = @At("RETURN"), cancellable = true)
    private void sableSafe$resolve(ServerLevel level, ItemStack stack,
                                   CallbackInfoReturnable<Optional<SableBlueprint>> cir) {
        sableSafe$error = null;
        var input = cir.getReturnValue().orElse(null);
        if (input == null) return;
        try {
            cir.setReturnValue(Optional.of(Guard.prepare(level, input)));
        } catch (IllegalArgumentException e) {
            if (!Guard.isRejection(e.getMessage())) throw e;
            sableSafe$error = e.getMessage();
            estimatedBudget = List.of();
            active = false;
            updateLastResult(BlueprintBuildStatus.FAILED, sableSafe$error, "", 0);
            cir.setReturnValue(Optional.empty());
        }
    }

    @ModifyConstant(method = {"tickServer", "skipCurrentBlock", "writeBudgetToClipboard"},
            constant = @Constant(stringValue = "Failed to read blueprint item payload."), require = 3)
    private String sableSafe$message(String original) {
        return sableSafe$error == null ? original : sableSafe$error;
    }
}
