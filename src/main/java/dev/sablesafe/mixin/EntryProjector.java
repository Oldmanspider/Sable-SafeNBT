package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.projector.ProjectorAdmission;
import dev.rew1nd.sableschematicapi.survival.projector.ProjectorAdmissionException;
import dev.sablesafe.Guard;
import dev.sablesafe.Messages;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = ProjectorAdmission.class, remap = false)
abstract class EntryProjector {
    // After the decode catch, before creating a plan, retaining tickets or scheduling terrain checks.
    @ModifyVariable(method = "begin", at = @At(value = "LOAD", ordinal = 0), ordinal = 0)
    private static SableBlueprint sableSafe$admit(SableBlueprint blueprint,
            @Local(argsOnly = true) ServerLevel level, @Local(argsOnly = true) Entity operator)
            throws ProjectorAdmissionException {
        SableBlueprint ready;
        try { ready = Guard.prepare(level, blueprint); }
        catch (IllegalArgumentException e) {
            String reason = Guard.rejection(e);
            if (operator instanceof ServerPlayer player) {
                String local = Messages.rejection(reason, player);
                if (!local.equals(reason)) player.displayClientMessage(Component.literal(local), true);
            }
            throw new ProjectorAdmissionException(reason, e);
        }
        if (operator instanceof ServerPlayer player) {
            String warning = Guard.notice(ready).render(player.getLanguage());
            if (!warning.isEmpty()) player.displayClientMessage(Component.literal(warning), false);
        }
        return ready;
    }
}
