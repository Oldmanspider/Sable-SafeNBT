package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.projector.ProjectorAdmission;
import dev.rew1nd.sableschematicapi.survival.projector.ProjectorAdmissionException;
import dev.sablesafe.Guard;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ProjectorAdmission.class, remap = false)
abstract class EntryProjector {
    // After the decode catch, before creating a plan, retaining tickets or scheduling terrain checks.
    @Inject(method = "begin", at = @At(value = "INVOKE", ordinal = 0,
            target = "Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;subLevels()Ljava/util/List;"))
    private static void sableSafe$admit(CallbackInfoReturnable<ProjectorAdmission> cir,
            @Local(argsOnly = true) ServerLevel level, @Local SableBlueprint blueprint)
            throws ProjectorAdmissionException {
        String error = Guard.check(level, blueprint, false);
        if (error != null) throw new ProjectorAdmissionException(error);
    }
}
