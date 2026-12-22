package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.command.SableBlueprintCommands;
import dev.sablesafe.Guard;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SableBlueprintCommands.class, remap = false)
abstract class EntryCommands {
    @Inject(method = "giveSurvivalBlueprint", cancellable = true, at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/survival/BlueprintPayloads;writeCompressed(Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;)[B"))
    private static void sableSafe$give(CallbackInfoReturnable<Integer> cir,
            @Local CommandSourceStack source, @Local SableBlueprint blueprint) {
        String error = Guard.check(source.getLevel(), blueprint, true);
        if (error != null) {
            source.sendFailure(Component.literal(error));
            cir.setReturnValue(0);
        }
    }
}
