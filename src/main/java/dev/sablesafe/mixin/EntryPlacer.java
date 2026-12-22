package dev.sablesafe.mixin;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintPlacer;
import dev.sablesafe.Guard;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = SableBlueprintPlacer.class, remap = false)
abstract class EntryPlacer {
    // The Vec3 overload delegates here. Replace the argument before any sublevel allocation.
    @ModifyVariable(method = "place(Lnet/minecraft/server/level/ServerLevel;Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;Ldev/rew1nd/sableschematicapi/survival/BlueprintPlacementPlan;)Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprintPlacer$Result;",
            at = @At("HEAD"), argsOnly = true, index = 1)
    private static SableBlueprint sableSafe$place(SableBlueprint blueprint, ServerLevel level) {
        return Guard.prepare(level, blueprint);
    }
}
