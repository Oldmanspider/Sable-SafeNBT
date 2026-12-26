package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintDecodeResult;
import dev.rew1nd.sableschematicapi.survival.BlueprintPayloads;
import dev.sablesafe.FilmBinding;
import dev.sablesafe.Guard;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BlueprintPayloads.class, remap = false)
abstract class FilmRead {
    @ModifyExpressionValue(method = "readCompressedWithDiagnostics", at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;loadWithDiagnostics(Lnet/minecraft/nbt/CompoundTag;)Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprintDecodeResult;"))
    private static SableBlueprintDecodeResult sableSafe$bind(SableBlueprintDecodeResult result, @Local CompoundTag tag) {
        ((Guard.Cache)result.blueprint()).sableSafe$expect(FilmBinding.expected(tag));
        return result;
    }
}
