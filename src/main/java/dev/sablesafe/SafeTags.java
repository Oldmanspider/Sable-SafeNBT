package dev.sablesafe;

import com.simibubi.create.AllTags;
import com.simibubi.create.api.schematic.nbt.PartialSafeNBT;
import com.simibubi.create.api.schematic.nbt.SafeNbtWriterRegistry;
import com.simibubi.create.compat.Mods;
import com.simibubi.create.foundation.utility.BlockHelper;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintMapperRegistry;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.*;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.BlueprintBuildPayloads;
import dev.rew1nd.sableschematicapi.survival.BlueprintNbtSanitizers;
import dev.sablesafe.mixin.PreviousSanitizer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A scoped adapter: the upstream context doesn't carry a level. Keep the previous fallback alive. */
final class SafeTags implements BlueprintNbtSanitizer {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("sable_safenbt", "create");
    private static final ThreadLocal<Scope> ACTIVE = new ThreadLocal<>();
    private final BlueprintNbtSanitizer previous;
    private SafeTags(BlueprintNbtSanitizer previous) { this.previous = previous; }
    static void install() {
        BlueprintNbtSanitizers.registerFallback(new SafeTags(PreviousSanitizer.sableSafe$previous()));
    }
    public ResourceLocation id() { return ID; }

    private static final class Scope {
        final ServerLevel level;
        final SableBlueprint blueprint;
        final MapperLinks links;
        boolean handled;
        Scope(ServerLevel level, SableBlueprint blueprint, MapperLinks links) {
            this.level = level;
            this.blueprint = blueprint;
            this.links = links;
        }
    }

    static CompoundTag project(ServerLevel level, SableBlueprint bp, SableBlueprint.SubLevelData body,
                               SableBlueprint.BlockData block, MapperLinks links) {
        Scope old = ACTIVE.get();
        Scope scope = new Scope(level, bp, links);
        ACTIVE.set(scope);
        try {
            var payload = BlueprintBuildPayloads.resolve(bp, body, block);
            if (payload.nbtDecision().mode() == BlueprintNbtLoadMode.DENY)
                throw Rejection.DENIED.error();
            if (!payload.nbtDecision().loadsNbt()) return null;
            CompoundTag tag = payload.effectiveBlockEntityTag();
            // FULL and other mods' fallback replacements must still cross Create's writer.
            return scope.handled ? tag : filter(level, payload.state(), tag, payload.ref(), links);
        } finally {
            if (old == null) ACTIVE.remove(); else ACTIVE.set(old);
        }
    }

    @Override public NbtSanitizeResult sanitize(BlueprintNbtSanitizeContext context) {
        Scope scope = ACTIVE.get();
        if (scope == null || scope.blueprint != context.blueprint()) {
            // The quote and the incremental placer consume an already projected snapshot.
            if (Guard.prepared(context.blueprint())) return NbtSanitizeResult.pass(context);
            return previous.sanitize(context);
        }
        NbtSanitizeResult result = previous.sanitize(context);
        if (result.mode() == BlueprintNbtLoadMode.DENY || result.mode() == BlueprintNbtLoadMode.NONE) return result;
        CompoundTag safe = filter(scope.level, context.state(), result.tag(), context.ref(), scope.links);
        scope.handled = true;
        return new NbtSanitizeResult(safe == null ? BlueprintNbtLoadMode.NONE : BlueprintNbtLoadMode.SANITIZED, safe);
    }

    static CompoundTag dynamic(ServerLevel level, BlockState state, CompoundTag tag) {
        if (state.is(BlueprintNbtPolicyTags.NO_NBT_LOAD)) return null;
        return filter(level, state, tag, null, null);
    }

    private static CompoundTag filter(ServerLevel level, BlockState state, CompoundTag input,
                                      BlueprintBlockRef ref, MapperLinks links) {
        if (input == null || !(state.getBlock() instanceof EntityBlock factory)) return null;
        // Select the factory from the placed block, not the untrusted tag. Never attach to the world.
        BlockEntity detached = factory.newBlockEntity(BlockPos.ZERO, state);
        if (detached == null || !detached.getType().isValid(state)) throw Guard.invalid();
        var type = detached.getType();
        String id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).toString();
        if (input.contains("id") && !id.equals(input.getString("id"))) throw Guard.invalid();
        var blockMapper = SableBlueprintMapperRegistry.get(state);
        var typeMapper = SableBlueprintMapperRegistry.get(type);
        boolean mapped = links != null && (blockMapper != null || typeMapper != null);
        CompoundTag safe = null;
        // Do not deserialize unsupported inventories just to discover there is no writer.
        if (AllTags.AllBlockTags.SAFE_NBT.matches(state) || detached instanceof PartialSafeNBT
                || SafeNbtWriterRegistry.REGISTRY.get(type) != null || Mods.FRAMEDBLOCKS.contains(state.getBlock())) {
            // Both the upstream sanitizer result and the cloned contraption own their input tag.
            detached.loadWithComponents(input, level.registryAccess());
            safe = BlockHelper.prepareBlockEntityData(level, state, detached);
        }
        if (safe == null && !mapped) return null;
        if (safe == null) safe = new CompoundTag();
        safe.remove("x"); safe.remove("y"); safe.remove("z");
        // 1.21.1 returns the backing map's keySet; do not allocate a list for each BE.
        safe.getAllKeys().removeIf(key -> key.startsWith("sable_schematic_api:"));
        if (mapped) {
            if (blockMapper != typeMapper) links.merge(blockMapper, ref, input, safe);
            if (GaugeLinks.handles(typeMapper, id)) {
                links.gauges().project(id, input, safe, detached, level.registryAccess());
            } else {
                links.merge(typeMapper, ref, input, safe);
            }
        }
        safe.putString("id", id);
        if (Costs.needsValidation(state, detached)) {
            // Dynamic quotes are state-only; don't grant unpaid BE-specific requirements.
            if (links == null) throw Rejection.UNSUPPORTED.error();
            BlockEntity clean = factory.newBlockEntity(BlockPos.ZERO, state);
            if (clean == null) throw Guard.invalid();
            clean.loadWithComponents(safe.copy(), level.registryAccess());
            var requirements = Costs.requirements(state, clean);
            links.recordCost(requirements, level.registryAccess());
        }
        return safe;
    }
}
