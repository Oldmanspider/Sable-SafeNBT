package dev.sablesafe.mixin;

import dev.rew1nd.sableschematicapi.survival.projector.ProjectorAdmission;
import dev.rew1nd.sableschematicapi.survival.projector.ProjectorBlockEntity;
import dev.sablesafe.Guard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ProjectorBlockEntity.class, remap = false)
abstract class ProjectorRevision {
    @Shadow private ProjectorAdmission admission;
    @Shadow protected abstract void fail(String reason);

    @Inject(method = "scan", cancellable = true, at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/survival/projector/ProjectorAdmission;validForPlacement(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)Z"))
    private void sableSafe$cancelStale(CallbackInfoReturnable<Integer> cir) {
        if (!Guard.prepared(admission.blueprint())) {
            fail(Guard.staleMessage()); // upstream cancels the scheduler and releases force-load tickets
            cir.setReturnValue(0);
        }
    }
}
