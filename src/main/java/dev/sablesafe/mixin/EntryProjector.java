package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.projector.ProjectorAdmission;
import dev.rew1nd.sableschematicapi.survival.projector.ProjectorAdmissionException;
import dev.sablesafe.Guard;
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
        catch (IllegalArgumentException e) { throw new ProjectorAdmissionException(Guard.rejection(e), e); }
        String warning = Guard.warning(ready);
        if (!warning.isEmpty() && operator instanceof ServerPlayer player)
            player.displayClientMessage(Component.literal(warning), false);
        return ready;
    }
}
