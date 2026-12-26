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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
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
        // Photomancy 1.0.3 uses Create as the fallback. Leave factory gauge billing to it.
        BlueprintBlockCostRules.register(AllBlocks.POWERED_SHAFT.get(), 600, Rule.SHAFT);
        registerFluids();
        // No hard dependency on Simulated. Only a preflight-validated pair may reach these rules.
        for (var part : MechanicalParts.Kind.values()) {
            if (part.auxiliary) BuiltInRegistries.BLOCK.getOptional(part.id).ifPresent(block ->
                    BlueprintBlockCostRules.register(block, 600, part == MechanicalParts.Kind.SPRING ? Rule.SPRING : Rule.AUX));
        }
        // Give dedicated integrations (and ordinary priority-zero registrations) first refusal.
        BlueprintBlockCostRules.register(Rule.SPECIAL.id(), -100, Costs::matches, Rule.SPECIAL,
                BlueprintBlockCostRuleCacheMode.NONE);
    }

    static void registerFluids() {
        // Photomancy caches the rule, not the quote. Check source status on every quote.
        BlueprintBlockCostRules.register(Blocks.WATER, 600, Rule.FLUID);
        BlueprintBlockCostRules.register(Blocks.LAVA, 600, Rule.FLUID);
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
        if (MechanicalParts.auxiliary(state)) return false;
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

    static CostQuote requirements(BlockState state, BlockEntity entity) {
        try {
            return convert(ItemRequirement.of(state, entity));
        } catch (Rejection.Failure e) {
            throw e;
        } catch (RuntimeException e) {
            Diagnostics.reason("requirement", e, Rejection.UNSUPPORTED);
            throw Rejection.UNSUPPORTED.error();
        }
    }

    static CostQuote convert(ItemRequirement full) {
        // Create combines block + BE itself. Do not add a default block or a second NBT fee.
        if (full.isInvalid()) throw Rejection.UNSUPPORTED.error();
        var lines = new ArrayList<CostLine>();
        for (ItemRequirement.StackRequirement entry : full.getRequiredItems()) {
            if (entry.usage != ItemRequirement.ItemUseType.CONSUME || entry.stack.isEmpty()
                    || (entry.getClass() != ItemRequirement.StackRequirement.class
                    && entry.getClass() != ItemRequirement.StrictNbtStackRequirement.class))
                throw Rejection.UNSUPPORTED.error();
            lines.add(new CostLine(Rule.SPECIAL.id(), entry.stack, entry.stack.getHoverName()));
        }
        return new CostQuote(lines, CostTiming.IMMEDIATE_BLOCK, CostSeverity.NORMAL).compact();
    }

    private enum Rule implements BlueprintBlockCostRule {
        SHAFT("powered_shaft"), FLUID("fluid"), SPRING("spring_pair"), AUX("owned_part"), SPECIAL("create_special_requirement");

        private final ResourceLocation id;

        Rule(String path) {
            id = ResourceLocation.fromNamespaceAndPath("sable_safenbt", path);
        }

        @Override public ResourceLocation id() { return id; }

        @Override
        public CostQuote quotePlacement(BlueprintBuildBlockPayload payload, BlueprintBlockCostContext context) {
            if (this == SPRING || this == AUX) {
                if (payload.block() == null || payload.subLevel() == null) throw Rejection.PART.error();
                return CostQuote.empty(CostTiming.IMMEDIATE_BLOCK);
            }
            if (this == SHAFT) {
                ItemStack shaft = AllBlocks.SHAFT.asStack(1);
                return CostQuote.of(new CostLine(id, shaft, shaft.getHoverName()), CostTiming.IMMEDIATE_BLOCK);
            }
            BlockState state = payload.state();
            if (this == FLUID) {
                if (!state.is(Blocks.LAVA) || !state.getFluidState().isSource())
                    return CostQuote.empty(CostTiming.IMMEDIATE_BLOCK);
                ItemStack bucket = new ItemStack(Items.LAVA_BUCKET);
                return CostQuote.of(new CostLine(id, bucket, bucket.getHoverName()), CostTiming.IMMEDIATE_BLOCK);
            }
            BlockEntity entity = ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state);
            if (entity == null) throw new IllegalArgumentException("Missing Create material block entity");
            entity.loadWithComponents(payload.effectiveBlockEntityTag(), context.level().registryAccess());
            return requirements(state, entity);
        }

        @Override
        public CostQuote quoteNbtLoad(BlueprintBuildBlockPayload payload, BlueprintBlockCostContext context) {
            if (this == SPRING) {
                var tag = payload.effectiveBlockEntityTag();
                if (tag == null) throw Rejection.PART.error();
                return springQuote(payload.ref(), tag, BuiltInRegistries.ITEM.getOptional(MechanicalParts.Kind.SPRING.id)
                        .orElseThrow(Rejection.UNSUPPORTED::error));
            }
            return CostQuote.empty(CostTiming.COMMIT);
        }
    }

    static CostQuote springQuote(dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef ref,
                                 net.minecraft.nbt.CompoundTag tag, net.minecraft.world.item.Item item) {
        if (item == Items.AIR) throw Rejection.UNSUPPORTED.error();
        if (!MechanicalParts.paysSpring(ref, MechanicalParts.reference(tag, MechanicalParts.GOAL)))
            return CostQuote.empty(CostTiming.COMMIT);
        var stack = new ItemStack(item, 1);
        return CostQuote.of(new CostLine(Rule.SPRING.id(), stack, stack.getHoverName()), CostTiming.COMMIT);
    }
}
