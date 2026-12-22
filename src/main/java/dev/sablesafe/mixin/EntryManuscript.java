package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.rew1nd.sableschematicapi.network.ManuscriptControlPayload;
import dev.rew1nd.sableschematicapi.network.ManuscriptUploadChunkPayload;
import dev.rew1nd.sableschematicapi.survival.manuscript.ManuscriptServerSessions;
import dev.sablesafe.EntryUploadContext;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = ManuscriptServerSessions.class, remap = false)
abstract class EntryManuscript {
    @WrapMethod(method = "handleUploadChunk")
    private static void sableSafe$upload(ServerPlayer player, ManuscriptUploadChunkPayload chunk, Operation<Void> original) {
        try (var ignored = new EntryUploadContext(player.serverLevel())) {
            original.call(player, chunk);
        }
    }

    @WrapMethod(method = "handleControl")
    private static void sableSafe$overwrite(ServerPlayer player, ManuscriptControlPayload payload, Operation<Void> original) {
        if (!"confirm_overwrite".equals(payload.action())) {
            original.call(player, payload);
            return;
        }
        try (var ignored = new EntryUploadContext(player.serverLevel())) {
            original.call(player, payload);
        }
    }

    // Let finishUpload run its normal staging cleanup, preserving the reason in the response.
    @ModifyConstant(method = {"finishUpload", "handleControl"}, require = 2,
            constant = {@Constant(stringValue = "blueprint_invalid"), @Constant(stringValue = "io_error")})
    private static String sableSafe$reason(String fallback) {
        return EntryUploadContext.reasonOr(fallback);
    }
}
