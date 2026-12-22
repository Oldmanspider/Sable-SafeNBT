package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintDecodeResult;
import dev.sablesafe.Guard;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Premade films were introduced in 1.0.2. Report the reason before the generic error handler. */
@Pseudo
@Mixin(targets = "dev.rew1nd.sableschematicapi.survival.premade.PremadeFilmPlacement", remap = false)
abstract class EntryPremade {
    @Inject(method = "place", cancellable = true, at = @At(value = "INVOKE", ordinal = 0,
            target = "Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprintDecodeResult;blueprint()Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;"))
    private static void sableSafe$premade(CallbackInfoReturnable<Boolean> cir,
            @Local(argsOnly = true) ServerPlayer player, @Local SableBlueprintDecodeResult decoded) {
        String error = Guard.check(player.serverLevel(), decoded.blueprint(), false);
        if (error == null) return;
        player.displayClientMessage(Component.literal(error), true);
        cir.setReturnValue(false);
    }
}
