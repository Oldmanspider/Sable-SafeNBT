package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.camera.CameraCaptureService;
import dev.sablesafe.Guard;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CameraCaptureService.class, remap = false)
abstract class EntryCamera {
    @Inject(method = {"capture", "captureSelected"}, require = 1, allow = 1, cancellable = true, at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/blueprint/SableBlueprint;isEmpty()Z"))
    private static void sableSafe$capture(CallbackInfoReturnable<CameraCaptureService.Result> cir,
            @Local(argsOnly = true) ServerPlayer player, @Local SableBlueprint blueprint) {
        String error = Guard.check(player.serverLevel(), blueprint, true);
        // Result.failure is package-private. Use its exact empty-capture representation.
        if (error != null) {
            player.displayClientMessage(Component.literal(error), false);
            cir.setReturnValue(new CameraCaptureService.Result(false, error, null, Set.of(), 0));
        }
    }
}
