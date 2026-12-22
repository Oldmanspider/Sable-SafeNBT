package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.*;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.*;
import dev.sablesafe.Guard;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;

/** Also protect integrations calling the incremental API without a cannon. */
@Mixin(value = SableBlueprintIncrementalPlacer.class, remap = false)
abstract class Incremental {
    @WrapMethod(method = "step")
    private static BlueprintBuildStepResult sableSafe$step(ServerLevel level, SableBlueprint bp,
            BlueprintPlacementPlan plan, BlueprintBuildProgress progress, BlueprintBuildTickBudget ticks,
            BlueprintBuildMaterialBudget materials, Operation<BlueprintBuildStepResult> original) {
        SableBlueprint ready;
        try { ready = Guard.prepare(level, bp); }
        catch (IllegalArgumentException e) { return BlueprintBuildStepResult.failed(e.getMessage()); }
        return original.call(level, ready, plan, progress, ticks, materials);
    }

    @WrapMethod(method = "skipCurrentBlock")
    private static BlueprintBuildStepResult sableSafe$skip(ServerLevel level, SableBlueprint bp,
            BlueprintPlacementPlan plan, BlueprintBuildProgress progress, Operation<BlueprintBuildStepResult> original) {
        SableBlueprint ready;
        try { ready = Guard.prepare(level, bp); }
        catch (IllegalArgumentException e) { return BlueprintBuildStepResult.failed(e.getMessage()); }
        return original.call(level, ready, plan, progress);
    }

    @WrapMethod(method = "estimateRemainingCost")
    private static CostQuote sableSafe$estimate(ServerLevel level, SableBlueprint bp,
            BlueprintBuildProgress progress, Operation<CostQuote> original) {
        SableBlueprint ready;
        try { ready = Guard.prepare(level, bp); }
        catch (IllegalArgumentException e) { return CostQuote.empty(CostTiming.INFORMATIONAL); }
        return original.call(level, ready, progress);
    }
}
