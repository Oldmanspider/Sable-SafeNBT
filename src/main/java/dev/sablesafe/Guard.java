package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtPolicyTags;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.sablesafe.mixin.BlueprintFactory;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.concurrent.atomic.AtomicLong;
import java.util.Set;

/** Admission belongs to the decoded blueprint, never a global map of players or file hashes. */
public final class Guard {
    private static final AtomicLong EPOCH = new AtomicLong();
    private Guard() {}

    public interface Cache {
        Plan sableSafe$get();
        void sableSafe$set(Plan plan);
        String sableSafe$expected();
        void sableSafe$expect(String fingerprint);
    }

    public interface QuoteNotice {
        Messages.Notice sableSafe$notice();
    }

    public record Plan(long epoch, int flags, Object dimension, SableBlueprint ready, Rejection error, Messages.Notice notice,
                       boolean skippedEntities, String fingerprint, Set<Integer> deferred) {
        boolean matches(long current, int enabled, Object key) {
            return epoch == current && flags == enabled && dimension == key;
        }
    }

    static void invalidate() { EPOCH.incrementAndGet(); }
    public static long revision() { return (EPOCH.get() << 3) | SableSafeNBT.flags(); }
    public static Messages.Notice notice(SableBlueprint bp) {
        Plan p = ((Cache) bp).sableSafe$get();
        return p == null || p.epoch() != EPOCH.get() || p.flags() != SableSafeNBT.flags() ? Messages.Notice.NONE : p.notice();
    }
    public static String warning(SableBlueprint bp) { return notice(bp).render(null); }
    // Only upstream text-only feedback channels need this reverse lookup.
    public static boolean isRejection(String message) {
        for (var reason : Rejection.values()) if (reason.text.equals(message)) return true;
        return false;
    }
    public static String rejection(Throwable ex) { return Diagnostics.reason("print", ex, Rejection.INVALID).text; }
    public static String staleMessage() { return Rejection.STALE.text; }
    public static boolean linkedPart(BlockState state) { return MechanicalParts.kind(state) != null; }
    public static boolean deferPart(BlockState state) { return MechanicalParts.auxiliary(state); }
    public static String fingerprint(SableBlueprint bp) { return current(bp).fingerprint(); }
    public static boolean skippedEntities(SableBlueprint bp) { return current(bp).skippedEntities(); }
    public static Set<Integer> deferredBodies(SableBlueprint bp) { return current(bp).deferred(); }
    private static Plan current(SableBlueprint bp) {
        Plan p = ((Cache)bp).sableSafe$get();
        if (p == null || p.ready() != bp || p.epoch() != EPOCH.get() || p.flags() != SableSafeNBT.flags())
            throw Rejection.STALE.error();
        return p;
    }

    public static String check(ServerLevel level, SableBlueprint blueprint) {
        var error = plan(level, blueprint).error();
        return error == null ? null : error.text;
    }

    public static SableBlueprint prepare(ServerLevel level, SableBlueprint input) {
        Plan p = plan(level, input);
        if (p.error() != null) throw p.error().error();
        return p.ready();
    }

    private static Plan plan(ServerLevel level, SableBlueprint blueprint) {
        Cache owner = (Cache) blueprint;
        long epoch = EPOCH.get();
        int flags = SableSafeNBT.flags();
        Plan p = owner.sableSafe$get();
        if (p != null) {
            if (p.matches(epoch, flags, level.dimension())) return p;
            // A projected copy cannot recreate removed records. Never overwrite its identity on failure.
            if (p.ready() == blueprint) return new Plan(epoch, flags, level.dimension(), null,
                    Rejection.STALE, Messages.Notice.NONE, false, null, Set.of());
        }
        try {
            String expected = owner.sableSafe$expected();
            FilmBinding.checkMarker(expected);
            var filter = new BlockFilter(flags);
            var entities = new EntityFilter(flags, level);
            SableBlueprint ready = compile(level, blueprint, entities, filter);
            String fingerprint = filter.fingerprint();
            FilmBinding.verify(expected, fingerprint);
            if (epoch != EPOCH.get() || flags != SableSafeNBT.flags()) throw Rejection.STALE.error();
            p = new Plan(epoch, flags, level.dimension(), ready, null, entities.notice(filter),
                    entities.skipped(), fingerprint, filter.deferredBodies());
            ((Cache) ready).sableSafe$set(p);
        } catch (RuntimeException ex) {
            var reason = Diagnostics.reason("preflight", ex, Rejection.INVALID);
            p = new Plan(epoch, flags, level.dimension(), null, reason, Messages.Notice.NONE, false, null, Set.of());
        }
        owner.sableSafe$set(p);
        return p;
    }

    public static boolean prepared(SableBlueprint bp) {
        Plan p = ((Cache) bp).sableSafe$get();
        return p != null && p.ready() == bp && p.epoch() == EPOCH.get() && p.flags() == SableSafeNBT.flags();
    }

    private static SableBlueprint compile(ServerLevel level, SableBlueprint bp, EntityFilter entities, BlockFilter filter) {
        var links = filter.mapperLinks(bp.subLevels());
        filter.header(bp);
        var extra = bp.globalExtraData();
        var bodies = filter.apply(bp.subLevels(), extra, entities,
                (body, block) -> SafeTags.project(level, bp, body, block, links),
                tag -> sanitizeDynamic(level, tag, filter));
        links.verify();
        return BlueprintFactory.create(bp.origin(), bp.rootBounds(), bp.hasCanonicalBounds(), bodies,
                extra, bp.preview());
    }

    private static final ResourceLocation SHAFT = ResourceLocation.fromNamespaceAndPath("create", "powered_shaft");

    static boolean keepBlock(BlockState state, int flags) {
        if (state.is(BlueprintNbtPolicyTags.BUILD_DENIED)) throw Rejection.DENIED.error();
        if (state.isAir() || state.is(Blocks.WATER) || state.is(Blocks.LAVA)
                || state.getBlock().asItem() != Items.AIR || SHAFT.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock())))
            return true;
        if (MechanicalParts.auxiliary(state)) return true; // Ownership is checked per instance by BlockFilter.
        if ((flags & Rules.SKIP_NO_ITEM) == 0) throw Rejection.NO_ITEM.error();
        return false;
    }

    private static void sanitizeDynamic(ServerLevel level, CompoundTag entity, BlockFilter filter) {
        if (!entity.contains("Contraption")) return;
        filter.dynamic(entity.getCompound("Contraption"), level.holderLookup(Registries.BLOCK),
                (state, data) -> SafeTags.dynamic(level, state, data));
    }

    static IllegalArgumentException invalid() { return Rejection.INVALID.error(); }
}
