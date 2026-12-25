package dev.sablesafe;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.api.schematic.requirement.SchematicRequirementRegistries;
import com.simibubi.create.api.schematic.requirement.SpecialBlockEntityItemRequirement;
import com.simibubi.create.api.schematic.requirement.SpecialBlockItemRequirement;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBlockCostContext;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBlockCostRule;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBlockCostRuleCacheMode;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintBuildBlockPayload;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostLine;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostQuote;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostSeverity;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostTiming;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class Costs {
    private Costs() {}

    public static void register() {
        // Override powered shafts even when Create's rule is the upstream fallback (1.0.3).
        BlueprintBlockCostRules.register(AllBlocks.POWERED_SHAFT.get(), 600, Rule.SHAFT);
        // Give dedicated integrations (and ordinary priority-zero registrations) first refusal.
        BlueprintBlockCostRules.register(Rule.SPECIAL.id(), -100, Costs::matches, Rule.SPECIAL,
                BlueprintBlockCostRuleCacheMode.NONE);
    }

    // Only the type/interface is intrinsic to the state. Never cache stacks, NBT or quotes;
    // even a pair of otherwise identical projectiles can carry different components.
    private record Kind(BlockEntityType<?> type, boolean special) {
        Kind(BlockEntity entity) {
            this(entity.getType(), entity instanceof SpecialBlockEntityItemRequirement);
        }
    }

    private static final Map<BlockState, Kind> KINDS = new ConcurrentHashMap<>();

    private static boolean candidate(BlockState state) {
        if (!(state.getBlock() instanceof EntityBlock)) return false;
        return switch (BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace()) {
            case "minecraft", "create", "copycats" -> false;
            default -> true;
        };
    }

    private static boolean special(BlockState state, Kind kind) {
        return kind.special() || state.getBlock() instanceof SpecialBlockItemRequirement
                || SchematicRequirementRegistries.BLOCK_ENTITIES.get(kind.type()) != null
                || SchematicRequirementRegistries.BLOCKS.get(state.getBlock()) != null;
    }

    private static boolean matches(BlueprintBuildBlockPayload payload) {
        BlockState state = payload.state();
        if (!payload.nbtDecision().loadsNbt() || !candidate(state)) return false;
        Kind kind = KINDS.computeIfAbsent(state, s -> {
            BlockEntity entity = ((EntityBlock) s.getBlock()).newBlockEntity(BlockPos.ZERO, s);
            return entity == null ? null : new Kind(entity);
        });
        return kind != null && special(state, kind);
    }

    static boolean needsValidation(BlockState state, BlockEntity entity) {
        return candidate(state) && special(state, KINDS.computeIfAbsent(state, s -> new Kind(entity)));
    }

    /** Called during admission, using the same detached, sanitized entity as the NBT guard. */
    public static void validate(BlockState state, BlockEntity sanitized) {
        if (sanitized == null || !candidate(state)) return;
        Kind kind = KINDS.computeIfAbsent(state, s -> new Kind(sanitized));
        if (special(state, kind)) checkedRequirement(state, sanitized);
    }

    private static ItemRequirement checkedRequirement(BlockState state, BlockEntity entity) {
        try {
            // Create combines block + BE itself. Do not add a default block or a second NBT fee.
            ItemRequirement full = ItemRequirement.of(state, entity);
            if (full.isInvalid()) throw new IllegalArgumentException("Invalid Create material requirement");
            for (ItemRequirement.StackRequirement entry : full.getRequiredItems()) {
                // Photomancy consumes exact stacks, not tool durability or arbitrary predicates.
                if (entry.usage != ItemRequirement.ItemUseType.CONSUME || entry.stack.isEmpty()
                        || (entry.getClass() != ItemRequirement.StackRequirement.class
                        && entry.getClass() != ItemRequirement.StrictNbtStackRequirement.class)) {
                    throw new IllegalArgumentException("Unsupported Create material requirement");
                }
            }
            return full;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Cannot quote Create materials for "
                    + BuiltInRegistries.BLOCK.getKey(state.getBlock()), e);
        }
    }

    private static CostQuote requirements(BlockState state, BlockEntity entity) {
        ItemRequirement full = checkedRequirement(state, entity);
        var lines = new ArrayList<CostLine>();
        for (ItemRequirement.StackRequirement entry : full.getRequiredItems()) {
            lines.add(new CostLine(Rule.SPECIAL.id(), entry.stack, entry.stack.getHoverName()));
        }
        return new CostQuote(lines, CostTiming.IMMEDIATE_BLOCK, CostSeverity.NORMAL).compact();
    }

    private enum Rule implements BlueprintBlockCostRule {
        SHAFT("powered_shaft"), SPECIAL("create_special_requirement");

        private final ResourceLocation id;

        Rule(String path) {
            id = ResourceLocation.fromNamespaceAndPath("sable_safenbt", path);
        }

        @Override public ResourceLocation id() { return id; }

        @Override
        public CostQuote quotePlacement(BlueprintBuildBlockPayload payload, BlueprintBlockCostContext context) {
            if (this == SHAFT) {
                ItemStack shaft = AllBlocks.SHAFT.asStack(1);
                return CostQuote.of(new CostLine(id, shaft, shaft.getHoverName()), CostTiming.IMMEDIATE_BLOCK);
            }
            BlockState state = payload.state();
            BlockEntity entity = ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state);
            if (entity == null) throw new IllegalArgumentException("Missing Create material block entity");
            entity.loadWithComponents(payload.effectiveBlockEntityTag(), context.level().registryAccess());
            return requirements(state, entity);
        }

        @Override
        public CostQuote quoteNbtLoad(BlueprintBuildBlockPayload payload, BlueprintBlockCostContext context) {
            return CostQuote.empty(CostTiming.COMMIT);
        }
    }
}
