package dev.sablesafe.mixin;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.compat.create.ContraptionPlaceParser;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = ContraptionPlaceParser.class, remap = false)
public interface ContraptionTypes {
    @Invoker("isContraptionType")
    static boolean dynamic(BlueprintPlaceSession session, EntityType<?> type) {
        throw new AssertionError();
    }
}
