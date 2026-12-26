package dev.sablesafe.mixin;

import dev.rew1nd.sableschematicapi.survival.BlueprintBuildProgress;
import dev.rew1nd.sableschematicapi.survival.SableBlueprintIncrementalPlacer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = SableBlueprintIncrementalPlacer.class, remap = false)
public interface ProgressLocks {
    @Invoker("unlockPlacedSubLevelLocksQuietly")
    static void unlock(ServerLevel level, BlueprintBuildProgress progress) {
        throw new AssertionError();
    }
}
