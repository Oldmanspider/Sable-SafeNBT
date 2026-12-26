package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.film.FilmBlueprintFreezer;
import dev.rew1nd.sableschematicapi.survival.manuscript.BlueprintManuscriptState;
import dev.rew1nd.sableschematicapi.survival.filmprinter.FilmPrinterBlockEntity;
import dev.sablesafe.FilmBinding;
import dev.sablesafe.Guard;
import dev.sablesafe.Messages;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FilmPrinterBlockEntity.class, remap = false)
abstract class EntryFilmPrinter implements Guard.QuoteNotice {
    @Unique private long sableSafe$revision = -1;
    @Unique private Messages.Notice sableSafe$warning = Messages.Notice.NONE;
    @Unique private String sableSafe$source;
    @Unique private String sableSafe$fingerprint;
    @Shadow protected abstract void invalidateQuote();

    public Messages.Notice sableSafe$notice() { return sableSafe$warning; }

    @Inject(method = {"invalidateQuote", "finishRejectedQuote"}, at = @At("HEAD"), require = 2)
    private void sableSafe$clear(CallbackInfo ci) {
        sableSafe$warning = Messages.Notice.NONE;
        sableSafe$source = null;
        sableSafe$fingerprint = null;
    }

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
    private SableBlueprint sableSafe$quote(SableBlueprint blueprint, ServerLevel level,
            @Local(index = 4) String sourceHash) {
        var ready = Guard.prepare(level, blueprint);
        sableSafe$warning = Guard.notice(ready);
        sableSafe$source = sourceHash;
        sableSafe$fingerprint = Guard.fingerprint(ready);
        return ready;
    }

    @WrapOperation(method = "tryStartTask", at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/survival/film/FilmBlueprintFreezer;freeze(Lnet/minecraft/server/MinecraftServer;Ldev/rew1nd/sableschematicapi/survival/manuscript/BlueprintManuscriptState;)Ldev/rew1nd/sableschematicapi/survival/film/FilmBlueprintFreezer$FrozenBlueprint;"))
    private FilmBlueprintFreezer.FrozenBlueprint sableSafe$freeze(MinecraftServer server, BlueprintManuscriptState manuscript,
            Operation<FilmBlueprintFreezer.FrozenBlueprint> original) {
        try (var ignored = new FilmBinding(sableSafe$source, sableSafe$fingerprint)) {
            return original.call(server, manuscript);
        }
    }

    @WrapOperation(method = {"advanceQuote", "tryStartTask"}, require = 3, at = @At(value = "INVOKE",
            target = "Ljava/lang/Exception;getMessage()Ljava/lang/String;"))
    private String sableSafe$reason(Exception e, Operation<String> op) { return Guard.rejection(e); }
}
