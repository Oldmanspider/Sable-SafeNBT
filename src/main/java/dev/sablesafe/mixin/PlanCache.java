package dev.sablesafe.mixin;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.sablesafe.Guard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = SableBlueprint.class, remap = false)
abstract class PlanCache implements Guard.Cache {
    @Unique private volatile Guard.Plan sableSafe$plan;
    public Guard.Plan sableSafe$get() { return sableSafe$plan; }
    public void sableSafe$set(Guard.Plan plan) { sableSafe$plan = plan; }
}
