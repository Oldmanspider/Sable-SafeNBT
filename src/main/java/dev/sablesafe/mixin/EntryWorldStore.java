package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.manuscript.BlueprintDocument;
import dev.rew1nd.sableschematicapi.survival.manuscript.BlueprintWorldStore;
import dev.sablesafe.EntryUploadContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlueprintWorldStore.class, remap = false)
abstract class EntryWorldStore {
    @Inject(method = "inspect(Ljava/nio/file/Path;)Ldev/rew1nd/sableschematicapi/survival/manuscript/BlueprintDocument;",
            at = @At(value = "INVOKE", target = "Ldev/rew1nd/sableschematicapi/survival/manuscript/BlueprintWorldStore;metadata(Lnet/minecraft/nbt/CompoundTag;)Ldev/rew1nd/sableschematicapi/survival/manuscript/BlueprintWorldStore$Metadata;"))
    private static void sableSafe$inspect(CallbackInfoReturnable<BlueprintDocument> cir,
            @Local String sha256, @Local SableBlueprint blueprint) {
        EntryUploadContext.checkManuscript(sha256, blueprint);
    }
}
