package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintNbtPolicyTags;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.*;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class BlockFilterTest {
    @BeforeAll static void bootstrap() {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static SubLevelData body(int id, int... indexes) {
        var blocks = new ArrayList<BlockData>();
        var tags = new ArrayList<CompoundTag>();
        for (int x = 0; x < indexes.length; x++) {
            int p = indexes[x];
            blocks.add(new BlockData(new BlockPos(x, 0, 0), p, p == 0 ? -1 : tags.size()));
            if (p != 0) {
                var tag = new CompoundTag();
                tag.putInt("test_position", x);
                tags.add(tag);
            }
        }
        return new SubLevelData(id, UUID.randomUUID(), new Pose3d(), new BoundingBox3i(0,0,0,8,0,0),
                BlockPos.ZERO, List.of(Blocks.STONE.defaultBlockState(), Blocks.END_PORTAL.defaultBlockState(),
                Blocks.CHEST.defaultBlockState()), blocks, tags, List.of(), new CompoundTag(), "test");
    }

    private static List<SubLevelData> apply(BlockFilter filter, CompoundTag extra, SubLevelData... bodies) {
        return filter.apply(List.of(bodies), extra, new EntityFilter(0, type -> fail()), (body, block) -> {
            assertEquals(2, block.paletteId(), "skipped block reached NBT projection");
            return body.blockEntities().get(block.blockEntityDataId());
        }, tag -> fail("unexpected entity"));
    }

    @Test void compactsNbtAndKeepsPositionsAndMaterialCounts() {
        var source = body(4, 0, 1, 1, 2, 0, 1, 2);
        var filter = new BlockFilter(Rules.SKIP_NO_ITEM);
        var result = apply(filter, new CompoundTag(), source).getFirst();
        assertEquals(3, filter.skipped());
        assertEquals(List.of(0,3,4,6), result.blocks().stream().map(b -> b.localPos().getX()).toList());
        assertEquals(List.of(-1,0,-1,1), result.blocks().stream().map(BlockData::blockEntityDataId).toList());
        assertEquals(List.of(3,6), result.blockEntities().stream().map(t -> t.getInt("test_position")).toList());
        assertEquals(7, source.blocks().size());
        assertEquals(5, source.blockEntities().size());
        assertEquals(source.sourceUuid(), result.sourceUuid());
        var costs = result.blocks().stream().map(b -> BlueprintBlockCostRules.quotePlacementForState(
                result.blockPalette().get(b.paletteId()), null)).reduce((a,b) -> a.merge(b)).orElseThrow().compact();
        assertEquals(2, costs.lines().size());
        assertTrue(costs.lines().stream().allMatch(l -> l.stack().getCount() == 2));
        assertTrue(costs.lines().stream().anyMatch(l -> l.stack().is(Items.CHEST)));
        assertTrue(costs.lines().stream().anyMatch(l -> l.stack().is(Items.STONE)));
    }

    @Test void skipsNoNbtBlocksAndPreservesInput() {
        var original = new SubLevelData(2, UUID.randomUUID(), new Pose3d(), new BoundingBox3i(0,0,0,1,0,0),
                BlockPos.ZERO, List.of(Blocks.STONE.defaultBlockState(), Blocks.NETHER_PORTAL.defaultBlockState()),
                List.of(new BlockData(BlockPos.ZERO,1,-1), new BlockData(BlockPos.ZERO.east(),0,-1)),
                List.of(), List.of(), new CompoundTag(), "test");
        var out = apply(new BlockFilter(Rules.SKIP_NO_ITEM), new CompoundTag(), original).getFirst();
        assertEquals(List.of(original.blocks().getLast()), out.blocks());
        assertEquals(2, original.blocks().size());
    }

    @Test void strictModeAndAllSkippedAreRejected() {
        assertEquals(Rejection.NO_ITEM.text, assertThrows(IllegalArgumentException.class,
                () -> apply(new BlockFilter(0), new CompoundTag(), body(1,0,1))).getMessage());
        assertEquals(Rejection.EMPTY.text, assertThrows(IllegalArgumentException.class,
                () -> apply(new BlockFilter(Rules.SKIP_NO_ITEM), new CompoundTag(), body(3,1,1))).getMessage());
    }

    @Test void emptyChildIsOmittedUnlessReferenced() {
        var child = body(2,1);
        var parent = body(5,0);
        var result = apply(new BlockFilter(Rules.SKIP_NO_ITEM), new CompoundTag(), child, parent);
        assertEquals(1, result.size());
        assertSame(parent, result.getFirst());
        var extra = new CompoundTag();
        var rope = new CompoundTag();
        rope.put("owner_ref", BlueprintRefTags.write(new BlueprintBlockRef(2, BlockPos.ZERO)));
        var ropes = new ListTag(); ropes.add(rope);
        var group = new CompoundTag(); group.put("ropes", ropes);
        extra.put("sable_schematic_api:simulated/rope_strand", group);
        assertEquals(Rejection.LINKED.text, assertThrows(IllegalArgumentException.class,
                () -> apply(new BlockFilter(Rules.SKIP_NO_ITEM), extra, child, parent)).getMessage());
        assertEquals(Rejection.LINKED.text, assertThrows(IllegalArgumentException.class,
                () -> apply(new BlockFilter(Rules.SKIP_NO_ITEM), extra, body(2,1,0))).getMessage());
    }

    @Test void explicitServerDenyWinsOverSkip() {
        var registry = BuiltInRegistries.BLOCK;
        var old = new HashMap<net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block>,
                List<net.minecraft.core.Holder<net.minecraft.world.level.block.Block>>>();
        registry.getTags().forEach(pair -> old.put(pair.getFirst(), pair.getSecond().stream().toList()));
        var custom = new HashMap<>(old);
        custom.put(BlueprintNbtPolicyTags.BUILD_DENIED, List.of(Blocks.END_PORTAL.builtInRegistryHolder()));
        try {
            registry.bindTags(custom);
            assertEquals(Rejection.DENIED.text, assertThrows(IllegalArgumentException.class,
                    () -> apply(new BlockFilter(Rules.SKIP_NO_ITEM), new CompoundTag(), body(1,0,1))).getMessage());
        } finally { registry.bindTags(old); }
    }

    @Test void optionalActorsAndUnrelatedVectorsDoNotRejectButMountsDo() {
        var contraption = new CompoundTag();
        var data = new CompoundTag();
        contraption.put("Blocks", data);
        var palette = new ListTag();
        palette.add(NbtUtils.writeBlockState(Blocks.NETHER_PORTAL.defaultBlockState()));
        palette.add(NbtUtils.writeBlockState(Blocks.STONE.defaultBlockState()));
        data.put("Palette", palette);
        var list = new ListTag();
        data.put("BlockList", list);
        for (int x = 0; x < 6; x++) {
            var entry = new CompoundTag();
            entry.putLong("Pos", BlockPos.asLong(x,0,0));
            entry.putInt("State", x % 2);
            if (x % 2 == 0) entry.put("Data", new CompoundTag());
            list.add(entry);
        }
        var linked = contraption.copy();
        var actors = new ListTag();
        var actor = new CompoundTag();
        actor.put("Pos", NbtUtils.writeBlockPos(BlockPos.ZERO));
        actors.add(actor);
        linked.put("Actors", actors);
        linked.put("Interactors", actors.copy());
        var addon = new CompoundTag(); addon.putString("Controller", "automatic");
        var offsets = new ListTag(); offsets.add(new IntArrayTag(new int[]{0,0,0}));
        addon.put("Offsets", offsets); linked.put("Addon", addon);
        var multiblock = linked.copy();
        var metadata = new CompoundTag(); metadata.put("Controller", NbtUtils.writeBlockPos(BlockPos.ZERO));
        var groups = new ListTag(); groups.add(metadata); multiblock.put("CapturedMultiblocks", groups);
        var filter = new BlockFilter(Rules.SKIP_NO_ITEM);
        filter.dynamic(contraption, BuiltInRegistries.BLOCK.asLookup(), (s,t) -> fail());
        assertEquals(3, filter.skipped());
        assertEquals(3, list.size());
        for (int i=0;i<3;i++) assertEquals(BlockPos.asLong(2*i+1,0,0), list.getCompound(i).getLong("Pos"));
        assertDoesNotThrow(() -> filter.dynamic(linked, BuiltInRegistries.BLOCK.asLookup(), (s,t) -> fail()));
        assertEquals(Rejection.LINKED.text, assertThrows(IllegalArgumentException.class,
                () -> filter.dynamic(multiblock, BuiltInRegistries.BLOCK.asLookup(), (s,t) -> fail())).getMessage());
    }

    @Test void dynamicCoordinatesMustBeLongAndUniqueBeforeAnySkip() {
        var tag = new CompoundTag(); var blocks = new CompoundTag(); tag.put("Blocks", blocks);
        var palette = new ListTag(); palette.add(NbtUtils.writeBlockState(Blocks.STONE.defaultBlockState()));
        palette.add(NbtUtils.writeBlockState(Blocks.NETHER_PORTAL.defaultBlockState()));
        var list = new ListTag(); var a = new CompoundTag(); a.putInt("State", 0); list.add(a);
        blocks.put("BlockList", list); blocks.put("Palette", palette);
        var filter = new BlockFilter(Rules.SKIP_NO_ITEM);
        Runnable run = () -> filter.dynamic(tag, BuiltInRegistries.BLOCK.asLookup(), (s,t) -> fail());
        assertThrows(Rejection.Failure.class, run::run);
        a.putInt("Pos", 3); assertThrows(Rejection.Failure.class, run::run);
        a.putLong("Pos", BlockPos.asLong(-7,-3,1)); run.run(); run.run();
        var b = a.copy(); list.add(b); assertThrows(Rejection.Failure.class, run::run);
        b.putInt("State", 1); assertThrows(Rejection.Failure.class, run::run);
    }

    @Test void planDigestTracksEffectiveContentNotUnrelatedFlags() {
        var body = body(4,0,1,2,0);
        var first = new BlockFilter(Rules.SKIP_NO_ITEM);
        var extra = new CompoundTag(); extra.putInt("Offset", 1); extra.putInt("Color", 2);
        apply(first, extra, body);
        var second = new BlockFilter(Rules.SKIP_NO_ITEM);
        var reordered = new CompoundTag(); reordered.putInt("Color", 2); reordered.putInt("Offset", 1);
        apply(second, reordered, body);
        assertEquals(first.fingerprint(), second.fingerprint());
        var changed = new BlockFilter(Rules.SKIP_NO_ITEM | Rules.OTHER);
        apply(changed, extra, body);
        assertEquals(first.fingerprint(), changed.fingerprint());
        var digestA = new PlanDigest(); var digestB = new PlanDigest();
        var one = body.blocks().getFirst(); var two = body.blocks().getLast();
        digestA.block(one, null); digestA.block(two, null);
        digestB.block(two, null); digestB.block(one, null);
        assertNotEquals(digestA.finish(), digestB.finish());
        var changedContent = new PlanDigest(); var samePosition = new PlanDigest();
        changedContent.block(one, extra); samePosition.block(one, null);
        assertNotEquals(changedContent.finish(), samePosition.finish());
    }
}
