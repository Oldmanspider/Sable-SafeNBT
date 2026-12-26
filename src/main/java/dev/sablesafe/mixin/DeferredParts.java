package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.BlueprintBuildProgress;
import dev.rew1nd.sableschematicapi.survival.BlueprintPlacementPlan;
import dev.rew1nd.sableschematicapi.survival.SableBlueprintIncrementalPlacer;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablesafe.Guard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A spring without its partner can self-destruct on the next tick. Stage it only at COMMIT. */
@Mixin(value = SableBlueprintIncrementalPlacer.class, remap = false)
abstract class DeferredParts {
    @Shadow private static ServerSubLevel ensureAllocated(ServerSubLevelContainer container,
            SableBlueprint.SubLevelData body, BlueprintPlacementPlan plan, BlueprintBuildProgress progress) {
        throw new AssertionError();
    }

    @ModifyExpressionValue(method = "placeBlockPhase", at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/survival/BlueprintBuildProgress;isBlockSkipped(ILnet/minecraft/core/BlockPos;)Z"))
    private static boolean sableSafe$stage(boolean skipped, @Local SableBlueprint.SubLevelData body,
            @Local SableBlueprint.BlockData block, @Share("deferred") LocalIntRef deferred) {
        if (skipped || !Guard.deferPart(body.blockPalette().get(block.paletteId()))) return skipped;
        deferred.set(deferred.get() + 1);
        return true; // Not recorded as a manual skip: the original commit still loads the block and its NBT.
    }

    @ModifyExpressionValue(method = "placeBlockPhase", at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/api/blueprint/survival/BlueprintBuildTickBudget;blockLimit()I"))
    private static int sableSafe$limit(int limit, @Share("deferred") LocalIntRef deferred) {
        return limit - deferred.get();
    }

    // Skip branch's result is discarded. Avoid allocating an empty body that Sable could GC before commit.
    @WrapOperation(method = "placeBlockPhase", at = @At(value = "INVOKE", ordinal = 1,
            target = "Ldev/rew1nd/sableschematicapi/survival/SableBlueprintIncrementalPlacer;ensureAllocated(Ldev/ryanhcode/sable/api/sublevel/ServerSubLevelContainer;Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint$SubLevelData;Ldev/rew1nd/sableschematicapi/survival/BlueprintPlacementPlan;Ldev/rew1nd/sableschematicapi/survival/BlueprintBuildProgress;)Ldev/ryanhcode/sable/sublevel/ServerSubLevel;"))
    private static ServerSubLevel sableSafe$wait(ServerSubLevelContainer container, SableBlueprint.SubLevelData body,
            BlueprintPlacementPlan plan, BlueprintBuildProgress progress, Operation<ServerSubLevel> original,
            @Local SableBlueprint.BlockData block) {
        if (Guard.deferPart(body.blockPalette().get(block.paletteId()))) return null;
        return original.call(container, body, plan, progress);
    }

    @WrapOperation(method = "commit", at = @At(value = "INVOKE", ordinal = 0,
            target = "Ldev/rew1nd/sableschematicapi/survival/SableBlueprintIncrementalPlacer;requirePlacedSubLevel(Ldev/ryanhcode/sable/api/sublevel/ServerSubLevelContainer;Ldev/rew1nd/sableschematicapi/survival/BlueprintBuildProgress;Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint$SubLevelData;)Ldev/ryanhcode/sable/sublevel/ServerSubLevel;"))
    private static ServerSubLevel sableSafe$allocate(ServerSubLevelContainer container, BlueprintBuildProgress progress,
            SableBlueprint.SubLevelData body, Operation<ServerSubLevel> original,
            @Local(argsOnly = true) SableBlueprint blueprint, @Local(argsOnly = true) BlueprintPlacementPlan plan) {
        if (progress.placedSubLevel(body.id()) == null && Guard.deferredBodies(blueprint).contains(body.id()))
            return ensureAllocated(container, body, plan, progress);
        return original.call(container, progress, body);
    }
}
