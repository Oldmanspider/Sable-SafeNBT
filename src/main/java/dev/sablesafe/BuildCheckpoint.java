package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.survival.*;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.BlueprintBuildProgress;
import dev.sablesafe.mixin.ProgressLocks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.function.Predicate;

/** Bound to one upstream progress object, not to the file name, player or cannon. */
public final class BuildCheckpoint {
    private static final String KEY = "sable_safenbt:build_plan";
    public static final String CHANGED = Messages.english("build.changed");
    public static final String LINKED = Messages.english("build.linked");
    public static final String UNREADABLE = Messages.english("build.unreadable");
    public static final CostQuote DENIED = new CostQuote(List.of(), CostTiming.INFORMATIONAL, CostSeverity.DENY);

    public interface Owner { BuildCheckpoint sableSafe$checkpoint(); }
    public interface CannonTask { void sableSafe$cancel(ServerLevel level); }
    public static final class Rejected extends IllegalArgumentException {
        private Rejected(String message) { super(message); }
    }

    private String fingerprint = "";
    private boolean verifiedSkips;

    public static BuildCheckpoint of(BlueprintBuildProgress progress) {
        return ((Owner) (Object) progress).sableSafe$checkpoint();
    }

    public void save(CompoundTag tag) {
        if (!fingerprint.isEmpty()) tag.putString(KEY, fingerprint);
    }

    public void load(CompoundTag tag) {
        fingerprint = tag.getString(KEY);
        verifiedSkips = false;
    }

    public void skipsChanged() { verifiedSkips = false; }

    public static boolean terminal(BlueprintBuildProgress progress) {
        return progress.phase() == BlueprintBuildPhase.DONE || progress.phase() == BlueprintBuildPhase.FAILED;
    }

    // forCannon may already have created a placement anchor for a brand-new direct API call.
    public static boolean fresh(BlueprintBuildProgress p) {
        return (p.phase() == BlueprintBuildPhase.DECODE || p.phase() == BlueprintBuildPhase.PLAN)
                && p.currentSubLevelIndex() == 0 && p.currentBlockIndex() == 0 && !p.commitCostConsumed()
                && p.placedSubLevels().isEmpty() && p.allocatedUuidMap().isEmpty() && p.skippedBlocks().isEmpty()
                && p.appliedOperationKeys().isEmpty() && p.postProcessOperations().isEmpty();
    }

    /** Preview must not attach a plan to a new job or cancel somebody else's progress. */
    public static SableBlueprint prepare(ServerLevel level, SableBlueprint bp, BlueprintBuildProgress progress,
                                         boolean start) {
        var ready = Guard.prepare(level, bp);
        if (!terminal(progress)) of(progress).check(progress, Guard.fingerprint(ready), ready.subLevels(),
                Guard::linkedPart, start);
        return ready;
    }

    void check(BlueprintBuildProgress p, String plan, List<SableBlueprint.SubLevelData> bodies,
               Predicate<BlockState> linked, boolean start) {
        if (plan == null || plan.isBlank() || (fingerprint.isEmpty() ? !fresh(p) : !fingerprint.equals(plan)))
            throw new Rejected(CHANGED);
        int i = p.currentSubLevelIndex();
        // At a tick boundary the block cursor may be exactly one past the last block.
        if (i > bodies.size() || p.currentBlockIndex() > (i == bodies.size() ? 0 : bodies.get(i).blocks().size()))
            throw new Rejected(CHANGED);
        if (!verifiedSkips) {
            if (!p.skippedBlocks().isEmpty()) {
                for (var body : bodies) for (var block : body.blocks()) {
                    if (p.isBlockSkipped(body.id(), block.localPos())
                            && linked.test(body.blockPalette().get(block.paletteId()))) throw new Rejected(CHANGED);
                }
            }
            verifiedSkips = true;
        }
        if (start) fingerprint = plan;
    }

    public static void fail(ServerLevel level, BlueprintBuildProgress progress) {
        if (terminal(progress)) return;
        progress.setPhase(BlueprintBuildPhase.FAILED);
        ProgressLocks.unlock(level, progress);
    }

    public static String message(RuntimeException e) {
        return e instanceof Rejected ? e.getMessage() : Guard.rejection(e);
    }
}
