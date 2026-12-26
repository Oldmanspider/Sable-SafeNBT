package dev.sablesafe.mixin;

import dev.rew1nd.sableschematicapi.api.blueprint.survival.*;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.*;
import dev.sablesafe.BuildCheckpoint;
import dev.sablesafe.Guard;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.List;
import java.util.Optional;

@Mixin(value = BlueprintCannonBlockEntity.class, remap = false)
abstract class Cannon implements BuildCheckpoint.CannonTask {
    @Shadow private List<BudgetLine> estimatedBudget;
    @Shadow private boolean active;
    @Shadow private BlueprintBuildProgress progress;
    @Shadow private int printCooldownTicks;
    @Shadow private String lastMissing;
    @Shadow private SableBlueprint cachedBlueprint;
    @Shadow private BlueprintBuildStatus lastStatus;
    @Shadow protected abstract void updateLastResult(BlueprintBuildStatus status, String message, String missing, int count);
    @Unique private String sableSafe$error;

    @Unique private ServerLevel sableSafe$server() {
        return ((BlockEntity) (Object) this).getLevel() instanceof ServerLevel level ? level : null;
    }

    public void sableSafe$cancel(ServerLevel level) {
        if (!BuildCheckpoint.fresh(progress)) BuildCheckpoint.fail(level, progress);
    }

    // Do not turn a pause, a rejected reset, or an unloaded chunk into an abandoned job.
    @Inject(method = {"ejectBlueprint", "onBlueprintPayloadChanged", "resetProgress"}, require = 3,
            at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
                    target = "Ldev/rew1nd/sableschematicapi/survival/BlueprintCannonBlockEntity;progress:Ldev/rew1nd/sableschematicapi/survival/BlueprintBuildProgress;"))
    private void sableSafe$discard(CallbackInfo ci) {
        var level = sableSafe$server();
        if (level != null) sableSafe$cancel(level);
        estimatedBudget = List.of();
    }

    @Inject(method = "updateLastResult", at = @At("RETURN"))
    private void sableSafe$clearFailedBudget(CallbackInfo ci) {
        if (progress.phase() == BlueprintBuildPhase.FAILED) estimatedBudget = List.of();
    }

    @Inject(method = "onInventoryChanged", at = @At("HEAD"))
    private void sableSafe$removed(int slot, CallbackInfo ci) {
        if (slot != BlueprintCannonBlockEntity.BLUEPRINT_SLOT) return;
        var level = sableSafe$server();
        if (level != null && ((BlueprintCannonBlockEntity) (Object) this).inventory().getStackInSlot(slot).isEmpty())
            sableSafe$cancel(level);
    }

    @Unique private void sableSafe$reject(ServerLevel level, String reason) {
        sableSafe$error = reason;
        estimatedBudget = List.of();
        if (active || !BuildCheckpoint.fresh(progress))
            BuildCheckpoint.fail(level, progress);
        active = false;
        printCooldownTicks = 0;
        updateLastResult(BlueprintBuildStatus.FAILED, reason, "", 0);
    }

    // Only change the outgoing display tag, not saved status, progress, or missing-material messages.
    @Inject(method = "getUpdateTag", at = @At("RETURN"))
    private void sableSafe$notice(CallbackInfoReturnable<CompoundTag> cir) {
        if (cachedBlueprint == null || lastStatus == BlueprintBuildStatus.FAILED
                || lastStatus == BlueprintBuildStatus.WAITING_FOR_MATERIALS) return;
        String warning = Guard.warning(cachedBlueprint);
        if (!warning.isEmpty()) {
            var tag = cir.getReturnValue();
            tag.putString("last_message", warning + " · " + tag.getString("last_message"));
        }
    }

    // All four callers (preview, clipboard, start, skip) already handle empty results.
    @Inject(method = "resolveBlueprint", at = @At("RETURN"), cancellable = true)
    private void sableSafe$resolve(ServerLevel level, ItemStack stack,
                                   CallbackInfoReturnable<Optional<SableBlueprint>> cir) {
        sableSafe$error = null;
        var input = cir.getReturnValue().orElse(null);
        if (input == null) {
            sableSafe$reject(level, BuildCheckpoint.UNREADABLE);
            return;
        }
        try {
            // Check before forCannon reads the saved anchor or creates a new one.
            cir.setReturnValue(Optional.of(BuildCheckpoint.prepare(level, input, progress, false)));
        } catch (RuntimeException e) {
            sableSafe$reject(level, BuildCheckpoint.message(e));
            cir.setReturnValue(Optional.empty());
        }
    }

    // A refused manual skip returns WAITING with no replacement quote. Keep the existing missing list.
    @ModifyArg(method = "skipCurrentBlock", index = 2, at = @At(value = "INVOKE", ordinal = 3,
            target = "Ldev/rew1nd/sableschematicapi/survival/BlueprintCannonBlockEntity;updateLastResult(Ldev/rew1nd/sableschematicapi/api/blueprint/survival/BlueprintBuildStatus;Ljava/lang/String;Ljava/lang/String;I)V"))
    private String sableSafe$missing(BlueprintBuildStatus status, String message, String missing, int count) {
        return missing.isEmpty() && status == BlueprintBuildStatus.WAITING_FOR_MATERIALS ? lastMissing : missing;
    }

    @ModifyConstant(method = {"tickServer", "skipCurrentBlock", "writeBudgetToClipboard"},
            constant = @Constant(stringValue = "Failed to read blueprint item payload."), require = 3)
    private String sableSafe$message(String original) {
        return sableSafe$error == null ? original : sableSafe$error;
    }
}
