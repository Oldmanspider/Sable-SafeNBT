package dev.sablesafe.mixin;

import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtSanitizer;
import dev.rew1nd.sableschematicapi.survival.BlueprintNbtSanitizers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = BlueprintNbtSanitizers.class, remap = false)
public interface PreviousSanitizer {
    @Accessor("fallback")
    static BlueprintNbtSanitizer sableSafe$previous() { throw new AssertionError(); }
}
