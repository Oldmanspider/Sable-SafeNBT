package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.survival.film.FilmBlueprintFreezer;
import dev.rew1nd.sableschematicapi.survival.manuscript.BlueprintDocument;
import dev.sablesafe.FilmBinding;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = FilmBlueprintFreezer.class, remap = false)
abstract class FilmFreeze {
    @Inject(method = "freeze", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/nbt/NbtIo;writeCompressed(Lnet/minecraft/nbt/CompoundTag;Ljava/io/OutputStream;)V"))
    private static void sableSafe$stamp(CallbackInfoReturnable<FilmBlueprintFreezer.FrozenBlueprint> cir,
            @Local CompoundTag root, @Local BlueprintDocument document) {
        FilmBinding.stamp(root, document.sha256());
    }
}
