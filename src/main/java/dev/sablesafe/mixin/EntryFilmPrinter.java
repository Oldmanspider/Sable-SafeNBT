package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.filmprinter.FilmPrinterBlockEntity;
import dev.sablesafe.Guard;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FilmPrinterBlockEntity.class, remap = false)
abstract class EntryFilmPrinter {
    @Unique private long sableSafe$revision = -1;
    @Shadow protected abstract void invalidateQuote();

    @Inject(method = {"advanceQuote", "tryStartTask"}, at = @At("HEAD"), require = 2)
    private void sableSafe$expire(ServerLevel level, CallbackInfo ci) {
        long revision = Guard.revision();
        if (revision != sableSafe$revision) {
            invalidateQuote();
            sableSafe$revision = revision;
        }
    }

    // advanceQuote catches IllegalArgumentException as source_invalid, clears the budget and
    // publishes a rejected quote. tryStartTask requires admission and the same hash + rotation.
    @ModifyExpressionValue(method = "advanceQuote", at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprintDecodeResult;blueprint()Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;"))
    private SableBlueprint sableSafe$quote(SableBlueprint blueprint, ServerLevel level) {
        return Guard.prepare(level, blueprint);
    }
}
