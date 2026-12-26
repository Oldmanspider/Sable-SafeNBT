package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintDiagnosticCategory;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintDiagnosticStage;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintPlacer;
import dev.sablesafe.Guard;
import dev.sablesafe.Messages;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SableBlueprintPlacer.class, remap = false)
abstract class EntryPlacer {
    private static final String PLACE = "place(Lnet/minecraft/server/level/ServerLevel;Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;Ldev/rew1nd/sableschematicapi/survival/BlueprintPlacementPlan;)Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprintPlacer$Result;";

    // The Vec3 overload delegates here. Replace the argument before any sublevel allocation.
    @ModifyVariable(method = PLACE, at = @At("HEAD"), argsOnly = true, index = 1)
    private static SableBlueprint sableSafe$place(SableBlueprint blueprint, ServerLevel level) {
        return Guard.prepare(level, blueprint);
    }

    @Inject(method = PLACE, at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/api/blueprint/BlueprintPlaceSession;diagnosticReport()Ldev/rew1nd/sableschematicapi/api/blueprint/BlueprintDiagnosticReport;"))
    private static void sableSafe$report(CallbackInfoReturnable<SableBlueprintPlacer.Result> cir,
            @Local(argsOnly = true) SableBlueprint blueprint, @Local BlueprintPlaceSession session) {
        var notice = Guard.notice(blueprint);
        if (notice == Messages.Notice.NONE || Messages.capture(notice)) return;
        String warning = notice.render(null);
        if (!warning.isEmpty()) {
            boolean skippedEntities = Guard.skippedEntities(blueprint);
            session.diagnostics().warn(skippedEntities ? BlueprintDiagnosticStage.PLACE_ENTITIES : BlueprintDiagnosticStage.PLACE_BLOCK_STATES,
                    skippedEntities ? BlueprintDiagnosticCategory.ENTITY_SKIPPED : BlueprintDiagnosticCategory.SKIPPED_BLOCK,
                    null, null, null, "sable_safenbt", warning, warning, null);
        }
    }
}
