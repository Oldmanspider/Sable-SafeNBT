package dev.sablesafe.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.rew1nd.sableschematicapi.survival.BlueprintCannonBlock;
import dev.sablesafe.BuildCheckpoint;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BlueprintCannonBlock.class, remap = false)
abstract class ProgressRemoval {
    // Upstream only looks up the BE on real block replacement, not when unloading a chunk.
    @ModifyExpressionValue(method = "onRemove", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity sableSafe$removed(BlockEntity entity) {
        if (entity instanceof BuildCheckpoint.CannonTask cannon && entity.getLevel() instanceof ServerLevel level)
            cannon.sableSafe$cancel(level);
        return entity;
    }
}
