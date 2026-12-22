package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.tool.BlueprintToolResult;
import dev.rew1nd.sableschematicapi.network.BlueprintToolServerActions;
import dev.sablesafe.EntryUploadContext;
import dev.sablesafe.Guard;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlueprintToolServerActions.class, remap = false)
abstract class EntryPlacementFeedback {
    @WrapMethod(method = "handleBlueprintTableUpload")
    private static void sableSafe$table(ServerPlayer player, CompoundTag data, Operation<Void> original) {
        try (var ignored = new EntryUploadContext(player.serverLevel())) {
            original.call(player, data);
        }
    }

    @ModifyConstant(method = "handleBlueprintTableUpload",
            constant = @Constant(stringValue = "sable_schematic_api.blueprint_table.ui.upload_failed"))
    private static String sableSafe$tableReason(String fallback) {
        return EntryUploadContext.reasonOr(fallback);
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
            player.displayClientMessage(Component.literal(reason).withStyle(ChatFormatting.RED), true);
            ci.cancel();
        }
    }
}
