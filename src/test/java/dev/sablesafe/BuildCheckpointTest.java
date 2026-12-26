package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.survival.*;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.BlockData;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.SubLevelData;
import dev.rew1nd.sableschematicapi.survival.BlueprintBuildProgress;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BuildCheckpointTest {
    @BeforeAll static void bootstrap() {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static SubLevelData body(int id) {
        return new SubLevelData(id, UUID.randomUUID(), new Pose3d(), new BoundingBox3i(0,0,0,2,0,0),
                BlockPos.ZERO, List.of(Blocks.STONE.defaultBlockState(), Blocks.CHEST.defaultBlockState()),
                List.of(new BlockData(BlockPos.ZERO, 0, -1), new BlockData(BlockPos.ZERO.east(), 1, -1)),
                List.of(), List.of(), new CompoundTag(), "test");
    }

    @Test void previewDoesNotBindButRestartChecksBothCursorsAndPlan() {
        var bodies = List.of(body(17), body(9));
        var p = new BlueprintBuildProgress();
        var checkpoint = new BuildCheckpoint();
        checkpoint.check(p, "preview", bodies, state -> false, false);
        checkpoint.check(p, "plan-A", bodies, state -> false, true);
        p.setPhase(BlueprintBuildPhase.ALLOCATE_AND_PLACE_BLOCKS);
        p.setCurrentSubLevelIndex(1);
        p.setCurrentBlockIndex(1);
        p.recordPlacedSubLevel(bodies.getFirst(), UUID.randomUUID(), BlockPos.ZERO);
        var tag = p.save();
        checkpoint.save(tag);

        var restored = BlueprintBuildProgress.load(tag.copy());
        var check = new BuildCheckpoint();
        check.load(tag.copy());
        assertEquals(p.placedSubLevels(), restored.placedSubLevels());
        assertThrows(BuildCheckpoint.Rejected.class, () -> check.check(restored, "plan-B", bodies, s -> false, false));
        assertThrows(BuildCheckpoint.Rejected.class, () -> check.check(restored, "plan-B", bodies, s -> false, true));
        check.check(restored, new String("plan-A"), bodies, s -> false, true);
        assertEquals(1, restored.currentSubLevelIndex());
        assertEquals(1, restored.currentBlockIndex());
        restored.setCurrentBlockIndex(2); // just completed this body
        check.check(restored, "plan-A", bodies, s -> false, true);
        restored.setCurrentBlockIndex(3);
        assertThrows(BuildCheckpoint.Rejected.class, () -> check.check(restored, "plan-A", bodies, s -> false, true));
        restored.setCurrentBlockIndex(0);
        restored.setCurrentSubLevelIndex(3);
        assertThrows(BuildCheckpoint.Rejected.class, () -> check.check(restored, "plan-A", bodies, s -> false, true));
    }

    @Test void unboundLegacyWorkCannotAdoptANewSequenceEvenWithZeroCursors() {
        var bodies = List.of(body(4), body(7));
        for (int i = 0; i < 8; i++) {
            var p = new BlueprintBuildProgress();
            switch (i) {
                case 0 -> p.setCurrentBlockIndex(1);
                case 1 -> p.setCurrentSubLevelIndex(1);
                case 2 -> p.recordPlacedSubLevel(bodies.getFirst(), UUID.randomUUID(), BlockPos.ZERO);
                case 3 -> p.recordAllocatedUuid(UUID.randomUUID(), UUID.randomUUID());
                case 4 -> p.markBlockSkipped(4, BlockPos.ZERO);
                case 5 -> p.setCommitCostConsumed(true);
                case 6 -> p.markOperationApplied("operation");
                case 7 -> p.setPhase(BlueprintBuildPhase.PRE_COMMIT_VALIDATE);
            }
            var legacy = BlueprintBuildProgress.load(p.save());
            var failure = assertThrows(BuildCheckpoint.Rejected.class,
                    () -> new BuildCheckpoint().check(legacy, "A", bodies, s -> false, true));
            assertEquals(BuildCheckpoint.CHANGED, BuildCheckpoint.message(failure));
        }
    }

    @Test void revalidatesSavedSkipsByBodyIdAndPositionOnlyOnce() {
        var bodies = List.of(body(42), body(12));
        var progress = new BlueprintBuildProgress();
        var checkpoint = new BuildCheckpoint();
        checkpoint.check(progress, "plan", bodies, s -> false, true);
        progress.markBlockSkipped(12, BlockPos.ZERO);
        var saved = progress.save();
        checkpoint.save(saved);
        var restored = BlueprintBuildProgress.load(saved);
        var check = new BuildCheckpoint();
        check.load(saved);
        check.check(restored, "plan", bodies, s -> s.is(Blocks.CHEST), false);
        check.check(restored, "plan", bodies, s -> fail("rechecked unchanged skips"), true);
        restored.markBlockSkipped(12, BlockPos.ZERO.east());
        check.skipsChanged();
        assertThrows(BuildCheckpoint.Rejected.class, () -> check.check(restored, "plan", bodies, s -> s.is(Blocks.CHEST), true));
        var tampered = restored.save();
        check.save(tampered);
        var afterRestart = new BuildCheckpoint();
        afterRestart.load(tampered);
        assertThrows(BuildCheckpoint.Rejected.class, () -> afterRestart.check(BlueprintBuildProgress.load(tampered),
                "plan", bodies, s -> s.is(Blocks.CHEST), false));
    }

    @Test void deniedEstimateIsNotFreeEvenWhenBothHaveNoLines() {
        var free = CostQuote.empty(CostTiming.INFORMATIONAL);
        assertNotEquals(CostSeverity.DENY, free.severity());
        assertTrue(BuildCheckpoint.DENIED.isEmpty());
        assertEquals(CostSeverity.DENY, BuildCheckpoint.DENIED.severity());
        assertEquals(CostSeverity.DENY, free.merge(BuildCheckpoint.DENIED).severity());
        assertEquals(CostSeverity.DENY, BuildCheckpoint.DENIED.merge(free).severity());
    }
}
