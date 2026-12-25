package dev.sablesafe;

import com.simibubi.create.AllBlocks;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtPolicyTags;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.*;
import dev.sablesafe.mixin.BlueprintFactory;
import dev.sablesafe.mixin.ContraptionTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** Admission belongs to the decoded blueprint, never a global map of players or file hashes. */
public final class Guard {
    private static final AtomicLong EPOCH = new AtomicLong();
    private static final System.Logger LOG = System.getLogger("SableSafeNBT");
    private Guard() {}

    public interface Cache {
        Plan sableSafe$get();
        void sableSafe$set(Plan plan);
    }

    public record Plan(long epoch, int flags, Object dimension, SableBlueprint ready, String error) {
        boolean matches(long current, int enabled, Object key) {
            return epoch == current && flags == enabled && dimension == key;
        }
    }

    static void invalidate() { EPOCH.incrementAndGet(); }
    public static long revision() { return (EPOCH.get() << 2) | SableSafeNBT.flags(); }
    public static boolean isRejection(String message) { return message != null && Rules.MESSAGES.contains(message); }

    public static String check(ServerLevel level, SableBlueprint blueprint, boolean saving) {
        if (!saving) return plan(level, blueprint).error();
        try {
            int flags = SableSafeNBT.flags();
            BlueprintPlaceSession session = null;
            for (var body : blueprint.subLevels()) {
                if (body.entities().isEmpty()) continue;
                if (session == null) session = classificationSession(level);
                for (var entry : body.entities()) checkEntity(session, entry.tag(), flags, true, 0);
            }
            return null;
        } catch (RuntimeException e) {
            return isRejection(e.getMessage()) ? e.getMessage() : Rules.BAD_ENTITY;
        }
    }

    public static SableBlueprint prepare(ServerLevel level, SableBlueprint input) {
        Plan p = plan(level, input);
        if (p.error() != null) throw new IllegalArgumentException(p.error());
        return p.ready();
    }

    private static Plan plan(ServerLevel level, SableBlueprint blueprint) {
        Cache owner = (Cache) blueprint;
        long epoch = EPOCH.get();
        int flags = SableSafeNBT.flags();
        Plan p = owner.sableSafe$get();
        if (p != null && p.matches(epoch, flags, level.dimension())) return p;
        try {
            SableBlueprint ready = compile(level, blueprint, flags);
            p = new Plan(epoch, flags, level.dimension(), ready, null);
            ((Cache) ready).sableSafe$set(p);
        } catch (RuntimeException ex) {
            String reason = ex.getMessage();
            if (!isRejection(reason)) {
                if (SableSafeNBT.diagnosticLogging()) {
                    LOG.log(System.Logger.Level.WARNING,
                            "Blueprint preflight failed: " + ex.getClass().getName(), ex);
                } else {
                    LOG.log(System.Logger.Level.WARNING, "Blueprint preflight failed: {0}", ex.getClass().getName());
                }
                reason = Rules.INVALID;
            }
            p = new Plan(epoch, flags, level.dimension(), null, reason);
        }
        owner.sableSafe$set(p);
        return p;
    }

    static boolean prepared(SableBlueprint bp) {
        Plan p = ((Cache) bp).sableSafe$get();
        return p != null && p.ready() == bp && p.epoch() == EPOCH.get() && p.flags() == SableSafeNBT.flags();
    }

    private static BlueprintPlaceSession classificationSession(ServerLevel level) {
        return new BlueprintPlaceSession(level, new Vector3d(), new CompoundTag());
    }

    private static SableBlueprint compile(ServerLevel level, SableBlueprint bp, int flags) {
        BlueprintPlaceSession session = null;
        for (var body : bp.subLevels()) {
            if (body.entities().isEmpty()) continue;
            if (session == null) session = classificationSession(level);
            for (var entity : body.entities()) checkEntity(session, entity.tag(), flags, false, 0);
        }
        var bodies = new ArrayList<SubLevelData>(bp.subLevels().size());
        var links = new MapperLinks();
        for (var body : bp.subLevels()) {
            var palette = body.blockPalette();
            boolean[] seen = new boolean[palette.size()];
            var tags = new ArrayList<CompoundTag>(body.blockEntities().size());
            // Most blocks have no BE and their index stays stable. Copy the list only on a change.
            List<BlockData> blocks = null;
            for (int blockIndex = 0; blockIndex < body.blocks().size(); blockIndex++) {
                var block = body.blocks().get(blockIndex);
                int i = block.paletteId();
                if (i < 0 || i >= seen.length) throw invalid();
                if (!seen[i]) {
                    if (!body.isPaletteAvailable(i)) throw invalid();
                    checkBlock(palette.get(i));
                    seen[i] = true;
                }
                if (block.hasBlockEntityData()) {
                    if (block.blockEntityDataId() >= body.blockEntities().size()) throw invalid();
                    CompoundTag safe = SafeTags.project(level, bp, body, block, links);
                    int index = safe == null ? BlockData.NO_BLOCK_ENTITY_DATA : tags.size();
                    if (safe != null) tags.add(safe);
                    if (index != block.blockEntityDataId()) {
                        if (blocks == null) blocks = new ArrayList<>(body.blocks());
                        blocks.set(blockIndex, new BlockData(block.localPos(), i, index));
                    }
                }
            }
            if (body.blockEntities().isEmpty() && body.entities().isEmpty()) {
                bodies.add(body);
                continue;
            }
            // SubLevelData owns copies of the tags. Never edit the source, even on rejection.
            var copy = new SubLevelData(body.id(), body.sourceUuid(), body.relativePose(), body.localBounds(),
                    body.anchorBounds(), body.blocksOrigin(), palette, body.rawBlockPalette(), body.unavailablePaletteIds(),
                    blocks == null ? body.blocks() : blocks, tags, body.entities(), body.extraData(), body.name());
            for (var entity : copy.entities()) sanitizeDynamic(level, entity.tag());
            bodies.add(copy);
        }
        links.verify();
        return BlueprintFactory.create(bp.origin(), bp.rootBounds(), bp.hasCanonicalBounds(), bodies,
                bp.globalExtraData(), bp.preview());
    }

    private static void checkBlock(BlockState state) {
        if (!state.isAir() && !AllBlocks.POWERED_SHAFT.has(state) && state.getBlock().asItem() == Items.AIR)
            throw new IllegalArgumentException(Rules.NO_ITEM);
        if (state.is(BlueprintNbtPolicyTags.BUILD_DENIED)) throw new IllegalArgumentException(Rules.DENIED);
    }

    private static void checkEntity(BlueprintPlaceSession session, CompoundTag tag, int flags, boolean saving, int depth) {
        if (depth > 32) throw new IllegalArgumentException(saving ? Rules.BAD_ENTITY : Rules.INVALID);
        EntityType<?> type = EntityType.byString(tag.getString("id")).orElseThrow(
                () -> new IllegalArgumentException(saving ? Rules.BAD_ENTITY : Rules.INVALID));
        boolean dynamic = ContraptionTypes.dynamic(session, type);
        String rejection = Rules.reject(flags, dynamic, saving);
        if (rejection != null) throw new IllegalArgumentException(rejection);
        // Upstream only has a cost operation for top-level, serialized contraptions.
        if (dynamic && (depth != 0 || !tag.contains("Contraption", Tag.TAG_COMPOUND)))
            throw new IllegalArgumentException(saving ? Rules.BAD_ENTITY : Rules.INVALID);
        if (!dynamic && tag.contains("Contraption")) throw new IllegalArgumentException(saving ? Rules.BAD_ENTITY : Rules.INVALID);
        ListTag passengers = tag.getList("Passengers", Tag.TAG_COMPOUND);
        for (int i = 0; i < passengers.size(); i++) checkEntity(session, passengers.getCompound(i), flags, saving, depth + 1);
    }

    private static void sanitizeDynamic(ServerLevel level, CompoundTag entity) {
        if (!entity.contains("Contraption")) return;
        CompoundTag data = entity.getCompound("Contraption").getCompound("Blocks");
        ListTag palette = data.getList("Palette", Tag.TAG_COMPOUND);
        ListTag list = data.getList("BlockList", Tag.TAG_COMPOUND);
        if (palette.isEmpty() || list.isEmpty()) throw invalid();
        var states = new BlockState[palette.size()];
        var lookup = level.holderLookup(Registries.BLOCK);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag block = list.getCompound(i);
            int id = block.getInt("State");
            if (!block.contains("State", Tag.TAG_INT) || id < 0 || id >= states.length) throw invalid();
            if (states[id] == null) {
                states[id] = NbtUtils.readBlockState(lookup, palette.getCompound(id));
                checkBlock(states[id]);
            }
            if (!block.contains("Data")) continue;
            CompoundTag safe = SafeTags.dynamic(level, states[id], block.getCompound("Data"));
            if (safe == null) block.remove("Data"); else block.put("Data", safe);
        }
    }

    static IllegalArgumentException invalid() { return new IllegalArgumentException(Rules.INVALID); }
}
