package dev.sablesafe;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.*;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.Pose3d;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Vector3d;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class EntityFilterTest {
    @BeforeAll static void init() {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
    }

    // Vanilla minecart stands in for the upstream type classifier in the unmodded registry.
    private static CompoundTag entity(boolean dynamic, CompoundTag... riders) {
        var tag = new CompoundTag();
        tag.putString("id", dynamic ? "minecraft:minecart" : "minecraft:pig");
        if (dynamic) tag.put("Contraption",new CompoundTag());
        var list = new ListTag(); list.addAll(List.of(riders));
        if (!list.isEmpty()) tag.put("Passengers",list);
        return tag;
    }
    private static SubLevelData body(CompoundTag... tags) {
        return new SubLevelData(1,new UUID(0,1),new Pose3d(),new BoundingBox3i(0,0,0,0,0,0),BlockPos.ZERO,
                List.of(Blocks.STONE.defaultBlockState()),List.of(new BlockData(BlockPos.ZERO,0,-1)),List.of(),
                Arrays.stream(tags).map(t -> new EntityData(new Vector3d(),t)).toList(),new CompoundTag(),"test");
    }
    private static SubLevelData project(SubLevelData source, int flags) {
        var entities = new EntityFilter(flags, type -> type == EntityType.MINECART);
        return new BlockFilter(flags).apply(List.of(source),new CompoundTag(),entities,(b,k) -> fail(),
                tag -> { if (tag.contains("Contraption")) assertTrue((flags & Rules.DYNAMIC) != 0); }).getFirst();
    }
    @Test void bothSwitchesOnlyAffectTheCopy() {
        var source = body(entity(true),entity(false));
        for (int flags=0; flags<4; flags++) {
            var filtered = project(source,flags);
            assertEquals(Integer.bitCount(flags),filtered.entities().size());
            assertEquals((flags & Rules.DYNAMIC) != 0, filtered.entities().stream().anyMatch(e -> e.tag().contains("Contraption")));
            assertEquals((flags & Rules.OTHER) != 0, filtered.entities().stream().anyMatch(e -> !e.tag().contains("Contraption")));
            assertEquals(source.blocks(),filtered.blocks());
            assertEquals(2,source.entities().size());
        }
    }
    @Test void noPromotionOfPassengersAndNoSeatMappingForSkippedRiders() {
        var cart = entity(true,entity(false));
        var seat = new CompoundTag(); seat.putUUID("Id",new UUID(1,2)); seat.putInt("Seat",0);
        var seats = new ListTag(); seats.add(seat); cart.getCompound("Contraption").put("Passengers",seats);
        var source = body(cart);
        assertTrue(project(source,Rules.OTHER).entities().isEmpty());
        var filtered = project(source,Rules.DYNAMIC).entities().getFirst().tag();
        assertFalse(filtered.contains("Passengers")); assertFalse(filtered.getCompound("Contraption").contains("Passengers"));
        assertEquals(cart,source.entities().getFirst().tag());
        assertEquals(cart,project(source,Rules.DYNAMIC | Rules.OTHER).entities().getFirst().tag());
    }
    @Test void nestedContraptionsAreNeverQuotedOrPromoted() {
        var source = body(entity(false,entity(true),entity(false,entity(true))));
        var result = project(source,Rules.DYNAMIC | Rules.OTHER);
        var passengers = result.entities().getFirst().tag().getList("Passengers",Tag.TAG_COMPOUND);
        assertEquals(1,passengers.size()); assertFalse(passengers.getCompound(0).contains("Passengers"));
        assertEquals(2,source.entities().getFirst().tag().getList("Passengers",Tag.TAG_COMPOUND).size());
    }
    @Test void missingTypeIsSkippedAndMismatchedKeptTagIsRejected() {
        var missing = entity(false); missing.putString("id","missing:entity");
        assertEquals(1,project(body(missing,entity(false)),Rules.OTHER).entities().size());
        var invalid = entity(false); invalid.put("Contraption",new CompoundTag());
        assertThrows(Rejection.Failure.class, () -> project(body(invalid),Rules.OTHER));
    }

    @Test void absentHoneyGlueNeverFallsBackToAnotherEntity() {
        var honey = new CompoundTag(); honey.putString("id","simulated:honey_glue");
        honey.put("From",net.createmod.catnip.math.VecHelper.writeNBT(net.minecraft.world.phys.Vec3.ZERO));
        honey.put("To",net.createmod.catnip.math.VecHelper.writeNBT(new net.minecraft.world.phys.Vec3(2,1,1)));
        for (int flags = 0; flags < 4; flags++) assertTrue(project(body(honey),flags).entities().isEmpty());
    }
}
