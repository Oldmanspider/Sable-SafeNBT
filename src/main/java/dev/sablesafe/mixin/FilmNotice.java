package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.network.FilmPrinterBudgetCheckPayload;
import dev.rew1nd.sableschematicapi.network.SableSchematicApiPackets;
import dev.rew1nd.sableschematicapi.survival.filmprinter.FilmPrinterBlockEntity;
import dev.sablesafe.Guard;
import dev.sablesafe.Messages;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Warn only the player receiving a new material snapshot. Do not misuse the rejection field. */
@Mixin(value = SableSchematicApiPackets.class, remap = false)
abstract class FilmNotice {
    @Inject(method = "handleFilmPrinterBudgetCheck", at = @At(value = "INVOKE",
            target = "Ldev/rew1nd/sableschematicapi/survival/filmprinter/FilmPrinterBlockEntity;materialSnapshot()Lnet/minecraft/nbt/CompoundTag;"))
    private static void sableSafe$notify(CallbackInfo ci, @Local ServerPlayer player, @Local FilmPrinterBlockEntity printer,
            @Local(argsOnly = true) FilmPrinterBudgetCheckPayload request) {
        if (!printer.quoteReady()) {
            // A shared snapshot and its hash must not depend on the viewer's language.
            String reason = printer.quoteIssue();
            if (Guard.isRejection(reason)) {
                String local = Messages.rejection(reason, player);
                if (!local.equals(reason)) player.displayClientMessage(Component.literal(local), true);
            }
            return;
        }
        var notice = ((Guard.QuoteNotice) (Object) printer).sableSafe$notice();
        // Automatic stock updates must not flood chat. Manual refresh gives a hoverable report.
        notice.send(player, notice.details().isEmpty() || (!request.forceRefresh() && !request.cachedHash().isEmpty()));
    }
}
