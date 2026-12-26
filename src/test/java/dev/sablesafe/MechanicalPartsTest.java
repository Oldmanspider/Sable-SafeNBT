package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.CostTiming;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.*;
import static dev.sablesafe.MechanicalParts.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

/** Offline ownership fixtures: use vanilla state properties, not a live Simulated world. */
class MechanicalPartsTest {
    @BeforeAll static void setup() {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(),List.of(),List.of(),List.of(),Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
    }
    final UUID parent = new UUID(0,1), child = new UUID(0,2);
    final BlueprintBlockRef a = new BlueprintBlockRef(1, BlockPos.ZERO);
    final BlueprintBlockRef b = new BlueprintBlockRef(2, BlockPos.ZERO);
    final MechanicalParts parts = new MechanicalParts();

    private CompoundTag bearingLink(UUID uuid) {
        var link = new CompoundTag();
        link.put("bearing_ref", BlueprintRefTags.write(a));
        link.put("plate_ref", BlueprintRefTags.write(b));
        link.putUUID("attached_sub_level_uuid", uuid);
        var links = new ListTag(); links.add(link);
        var root = new CompoundTag(); var group = new CompoundTag(); group.put("links", links);
        root.put(MechanicalParts.BEARINGS, group);
        return root;
    }

    @Test void bearingRequiresUniqueParentAndCorrectChildBody() {
        parts.add(a, BEARING, Direction.NORTH, true, parent, null);
        parts.add(b, PLATE, Direction.WEST, false, child, null);
        assertThrows(Rejection.Failure.class, () -> parts.verify(bearingLink(parent)));
        assertDoesNotThrow(() -> parts.verify(bearingLink(child)));
        assertTrue(PLATE.auxiliary); assertFalse(BEARING.auxiliary);
    }

    @Test void orphanAndDuplicatePlateAreNotFree() {
        parts.add(b, PLATE, Direction.WEST, false, child, null);
        assertThrows(Rejection.Failure.class, () -> parts.verify(new CompoundTag()));
        parts.add(a, BEARING, Direction.EAST, true, parent, null);
        var root = bearingLink(child);
        var links = root.getCompound(MechanicalParts.BEARINGS).getList("links", Tag.TAG_COMPOUND);
        links.add(links.getCompound(0).copy());
        assertThrows(Rejection.Failure.class, () -> parts.verify(root));
    }

    private void spring(BlueprintBlockRef source, UUID uuid, BlueprintBlockRef target, boolean controller, double length) {
        var data = new CompoundTag(); data.put(MechanicalParts.GOAL, BlueprintRefTags.write(target));
        data.putBoolean("sable_schematic_api:spring_goal_has_sub_level", true);
        data.putBoolean("Controller", controller); data.putDouble("DesiredLength", length);
        parts.record(SPRING, source.subLevelId(), uuid, source.localPos(), Blocks.OBSERVER.defaultBlockState(), data);
    }

    @Test void onlyCanonicalByteRolesAreAcceptedBeforeAndAfterProjection() {
        var input = new CompoundTag();
        assertThrows(Rejection.Failure.class, () -> MechanicalParts.springController(null));
        assertThrows(Rejection.Failure.class, () -> MechanicalParts.springController(input));
        for (var invalid : List.of(IntTag.valueOf(1), StringTag.valueOf("0"), ByteTag.valueOf((byte)-1), ByteTag.valueOf((byte)2))) {
            input.put("Controller", invalid);
            assertEquals(Rejection.PART, assertThrows(Rejection.Failure.class,
                    () -> MechanicalParts.springController(input)).reason);
        }
        input.putBoolean("Controller",false); assertFalse(MechanicalParts.springController(input));
        input.putBoolean("Controller",true); assertTrue(MechanicalParts.springController(input));
    }

    @Test void springChargesExactlyOneCommitUnitRegardlessOfDirection() {
        spring(b, child, a, true, 1.75); spring(a, parent, b, false, 1.75);
        parts.verify(new CompoundTag());
        assertNotEquals(MechanicalParts.paysSpring(a,b), MechanicalParts.paysSpring(b,a));
        var adjacent = new BlueprintBlockRef(1, BlockPos.ZERO.east());
        assertNotEquals(MechanicalParts.paysSpring(a,adjacent), MechanicalParts.paysSpring(adjacent,a));
        assertThrows(Rejection.Failure.class, () -> MechanicalParts.paysSpring(a,a));
        var left = new CompoundTag(); left.put(MechanicalParts.GOAL, BlueprintRefTags.write(b));
        var right = new CompoundTag(); right.put(MechanicalParts.GOAL, BlueprintRefTags.write(a));
        var quote = Costs.springQuote(a, left, Items.STRING).merge(Costs.springQuote(b, right, Items.STRING));
        assertEquals(CostTiming.COMMIT, quote.timing());
        assertEquals(1, quote.lines().size());
        assertEquals(1, quote.lines().getFirst().stack().getCount());
        assertThrows(Rejection.Failure.class, () -> Costs.springQuote(a, left, Items.AIR));
    }

    @Test void refusesOrphanDuplicateAndInvalidSpring() {
        assertThrows(Rejection.Failure.class, () -> spring(a,parent,b,true,Double.NaN));
        spring(a,parent,b,true,1.1);
        assertThrows(Rejection.Failure.class, () -> parts.verify(new CompoundTag()));
        assertThrows(Rejection.Failure.class, () -> spring(a,parent,b,false,2));
        spring(b,child,a,true,1.1);
        assertThrows(Rejection.Failure.class, () -> parts.verify(new CompoundTag()));
    }

    private MechanicalParts dock(boolean powered, Direction facing, int distance) {
        var p = new MechanicalParts();
        var state = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, facing)
                .setValue(BlockStateProperties.POWERED, powered);
        p.record(DOCK, 1, parent, BlockPos.ZERO, state, null);
        p.record(PAIRED, 1, parent, BlockPos.ZERO.east(distance),
                state.setValue(BlockStateProperties.FACING, Direction.WEST), null);
        return p;
    }
    @Test void pairedDockNeedsPoweredAdjacentOpposingOwner() {
        var extra = new CompoundTag();
        dock(true,Direction.EAST,1).verify(extra);
        assertThrows(Rejection.Failure.class, () -> dock(false,Direction.EAST,1).verify(extra));
        assertThrows(Rejection.Failure.class, () -> dock(true,Direction.NORTH,1).verify(extra));
        assertThrows(Rejection.Failure.class, () -> dock(true,Direction.EAST,2).verify(extra));
    }

    @Test void filmBindingIsScopedAndLegacyFilmsRemainReadable() {
        var root = new CompoundTag();
        assertNull(FilmBinding.expected(root));
        String hash = "a".repeat(64);
        try (var binding = new FilmBinding("source", hash)) {
            assertThrows(Rejection.Failure.class, () -> FilmBinding.stamp(root, "changed"));
            FilmBinding.stamp(root, "source");
        }
        FilmBinding.verify(FilmBinding.expected(root), hash);
        assertThrows(Rejection.Failure.class, () -> FilmBinding.verify(FilmBinding.expected(root), "b".repeat(64)));
        var unrelated = new CompoundTag(); FilmBinding.stamp(unrelated, "source");
        assertNull(FilmBinding.expected(unrelated));
    }

    @Test void malformedFilmMarkerIsNotTreatedAsLegacy() {
        var root = new CompoundTag();
        assertDoesNotThrow(() -> FilmBinding.checkMarker(FilmBinding.expected(root)));
        for (Tag value : List.of(IntTag.valueOf(1), new CompoundTag(), StringTag.valueOf(""), StringTag.valueOf("short"),
                StringTag.valueOf("x".repeat(64)), StringTag.valueOf("a".repeat(65)))) {
            root.put("sable_safenbt:projection_v1", value);
            var marker = assertDoesNotThrow(() -> FilmBinding.expected(root));
            assertNotNull(marker);
            assertEquals(Rejection.INVALID,assertThrows(Rejection.Failure.class,() -> FilmBinding.checkMarker(marker)).reason);
        }
    }
}
