package dev.sablesafe.mixin;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.preview.SableBlueprintPreview;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import net.minecraft.nbt.CompoundTag;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import java.util.List;

// The public constructors reset hasCanonicalBounds, shifting the projected ship.
@Mixin(value = SableBlueprint.class, remap = false)
public interface BlueprintFactory {
    @Invoker("<init>")
    static SableBlueprint create(Vector3dc origin, BoundingBox3d bounds, boolean canonical,
            List<SableBlueprint.SubLevelData> bodies, CompoundTag extra, SableBlueprintPreview preview) {
        throw new AssertionError();
    }
}
