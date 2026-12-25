package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.rew1nd.sableschematicapi.blueprint.tool.BlueprintToolResult;
import dev.rew1nd.sableschematicapi.network.BlueprintToolServerActions;
import dev.sablesafe.Guard;
import dev.sablesafe.Messages;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlueprintToolServerActions.class, remap = false)
abstract class EntryPlacementFeedback {
    @WrapOperation(method = {"placeCameraBytes", "handleLoadBlueprint"}, require = 2, at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/blueprint/tool/BlueprintToolService;loadBytes(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;[BLjava/lang/String;)Ldev/rew1nd/sableschematicapi/blueprint/tool/BlueprintToolResult;"))
    private static BlueprintToolResult sableSafe$language(ServerLevel level, Vec3 origin, byte[] bytes, String name,
            Operation<BlueprintToolResult> original, @Local(argsOnly = true) ServerPlayer player) {
        return Messages.withToolLanguage(player.getLanguage(), () -> original.call(level, origin, bytes, name));
    }

    @Inject(method = "placeCameraBytes", at = @At(value = "INVOKE", ordinal = 0,
            target = "Ldev/rew1nd/sableschematicapi/blueprint/tool/BlueprintToolResult;success()Z"))
    private static void sableSafe$cameraNotice(CallbackInfo ci, @Local(argsOnly = true) ServerPlayer player,
            @Local BlueprintToolResult result) {
        if (!result.success()) return;
        for (var diagnostic : result.diagnostics().diagnostics()) {
            if ("sable_safenbt".equals(diagnostic.subject())) {
                player.displayClientMessage(Component.literal(diagnostic.playerMessage()), false);
                break;
            }
        }
    }

    // Both handlers discard loadBytes' error. Only expose our own messages, not decode exceptions.
    @Inject(method = {"placeCameraBytes", "handleLoadBlueprint"}, cancellable = true, require = 2,
            at = @At(value = "INVOKE", ordinal = 0,
                    target = "Ldev/rew1nd/sableschematicapi/blueprint/tool/BlueprintToolResult;success()Z"))
    private static void sableSafe$feedback(CallbackInfo ci, @Local(argsOnly = true) ServerPlayer player,
            @Local BlueprintToolResult result) {
        if (result.success()) return;
        String prefix = "Failed to load Sable blueprint: ";
        String reason = result.message();
        if (reason.startsWith(prefix)) reason = reason.substring(prefix.length());
        if (Guard.isRejection(reason)) {
            player.displayClientMessage(Component.literal(Messages.rejection(reason, player)).withStyle(ChatFormatting.RED), true);
            ci.cancel();
        }
    }
}
