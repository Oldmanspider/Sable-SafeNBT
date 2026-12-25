package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintDecodeResult;
import dev.rew1nd.sableschematicapi.survival.premade.PremadeFilmPlacement;
import dev.sablesafe.Guard;
import dev.sablesafe.Messages;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Premade films were introduced in 1.0.2. Report the reason before the generic error handler. */
@Mixin(value = PremadeFilmPlacement.class, remap = false)
abstract class EntryPremade {
    @Inject(method = "place", cancellable = true, at = @At(value = "INVOKE", ordinal = 0,
            target = "Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprintDecodeResult;blueprint()Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;"))
    private static void sableSafe$premade(CallbackInfoReturnable<Boolean> cir,
            @Local(argsOnly = true) ServerPlayer player, @Local SableBlueprintDecodeResult decoded) {
        String error = Guard.check(player.serverLevel(), decoded.blueprint());
        if (error == null) {
            String warning = Guard.notice(decoded.blueprint()).render(player.getLanguage());
            if (!warning.isEmpty()) player.displayClientMessage(Component.literal(warning), false);
            return;
        }
        player.displayClientMessage(Component.literal(Messages.rejection(error, player)), true);
        cir.setReturnValue(false);
    }
}
