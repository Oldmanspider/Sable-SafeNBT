package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.*;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.*;
import dev.sablesafe.BuildCheckpoint;
import dev.sablesafe.Guard;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Also protect integrations calling the incremental API without a cannon. */
@Mixin(value = SableBlueprintIncrementalPlacer.class, remap = false)
abstract class Incremental {
    @WrapOperation(method = {"step", "skipCurrentBlock"}, require = 2,
            at = @At(value = "INVOKE", target = "Ljava/lang/RuntimeException;getMessage()Ljava/lang/String;"))
    private static String sableSafe$reason(RuntimeException failure, Operation<String> original) {
        return BuildCheckpoint.message(failure);
    }

    // Keep the upstream best-effort catch, but report failures via the same rate-limited server diagnostics.
    @WrapOperation(method = "unlockPlacedSubLevelLocksQuietly", at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/survival/SableBlueprintIncrementalPlacer;unlockPlacedSubLevelLocks(Lnet/minecraft/server/level/ServerLevel;Ldev/rew1nd/sableschematicapi/survival/BlueprintBuildProgress;)V"))
    private static void sableSafe$unlock(ServerLevel level, BlueprintBuildProgress progress, Operation<Void> original) {
        try { original.call(level, progress); }
        catch (RuntimeException e) {
            Guard.rejection(e);
            throw e;
        }
    }

    @WrapMethod(method = "step")
    private static BlueprintBuildStepResult sableSafe$step(ServerLevel level, SableBlueprint bp,
            BlueprintPlacementPlan plan, BlueprintBuildProgress progress, BlueprintBuildTickBudget ticks,
            BlueprintBuildMaterialBudget materials, Operation<BlueprintBuildStepResult> original) {
        SableBlueprint ready;
        try { ready = BuildCheckpoint.prepare(level, bp, progress, true); }
        catch (RuntimeException e) {
            BuildCheckpoint.fail(level, progress);
            return BlueprintBuildStepResult.failed(BuildCheckpoint.message(e));
        }
        var result = original.call(level, ready, plan, progress, ticks, materials);
        // A policy-denied block is a returned FAILED, not an exception in upstream's catch/unlock path.
        if (result.status() == BlueprintBuildStatus.FAILED) BuildCheckpoint.fail(level, progress);
        return result;
    }

    @WrapMethod(method = "skipCurrentBlock")
    private static BlueprintBuildStepResult sableSafe$skip(ServerLevel level, SableBlueprint bp,
            BlueprintPlacementPlan plan, BlueprintBuildProgress progress, Operation<BlueprintBuildStepResult> original) {
        SableBlueprint ready;
        try { ready = BuildCheckpoint.prepare(level, bp, progress, true); }
        catch (RuntimeException e) {
            BuildCheckpoint.fail(level, progress);
            return BlueprintBuildStepResult.failed(BuildCheckpoint.message(e));
        }
        return original.call(level, ready, plan, progress);
    }

    // The second allocation site is inside the loop, after advancing past empty/completed bodies.
    // Check the exact candidate before allocating; let upstream advance over any previous manual skips.
    @Inject(method = "skipCurrentBlock", cancellable = true, at = @At(value = "INVOKE", ordinal = 1,
            target = "Ldev/rew1nd/sableschematicapi/survival/SableBlueprintIncrementalPlacer;ensureAllocated(Ldev/ryanhcode/sable/api/sublevel/ServerSubLevelContainer;Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint$SubLevelData;Ldev/rew1nd/sableschematicapi/survival/BlueprintPlacementPlan;Ldev/rew1nd/sableschematicapi/survival/BlueprintBuildProgress;)Ldev/ryanhcode/sable/sublevel/ServerSubLevel;"))
    private static void sableSafe$linked(CallbackInfoReturnable<BlueprintBuildStepResult> cir,
            @Local(argsOnly = true) BlueprintBuildProgress progress, @Local SableBlueprint.SubLevelData body,
            @Local SableBlueprint.BlockData block) {
        if (!progress.isBlockSkipped(body.id(), block.localPos()) && Guard.linkedPart(body.blockPalette().get(block.paletteId())))
            cir.setReturnValue(BlueprintBuildStepResult.status(BlueprintBuildStatus.WAITING_FOR_MATERIALS,
                    Component.literal(BuildCheckpoint.LINKED)));
    }

    // 1.0.3 preserves DENY across merge() and checks it before both payment phases.
    @WrapMethod(method = "estimateRemainingCost")
    private static CostQuote sableSafe$estimate(ServerLevel level, SableBlueprint bp,
            BlueprintBuildProgress progress, Operation<CostQuote> original) {
        if (progress.phase() == BlueprintBuildPhase.FAILED) return BuildCheckpoint.DENIED;
        try {
            var ready = BuildCheckpoint.prepare(level, bp, progress, false);
            return original.call(level, ready, progress);
        } catch (RuntimeException e) {
            if (!(e instanceof BuildCheckpoint.Rejected)) Guard.rejection(e);
            return BuildCheckpoint.DENIED;
        }
    }
}
