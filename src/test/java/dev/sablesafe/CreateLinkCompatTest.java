package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class CreateLinkCompatTest {
    private static final String MAPPER = "dev.rew1nd.sableschematicapi.compat.create.CreateLinkMapper";
    private static final String REF = "sable_schematic_api:link_target";
    private static final BlockPos SOURCE = new BlockPos(10, 20, 30);
    private static final BlockPos TARGET = new BlockPos(123, 64, -45);
    private static final BlueprintBlockRef TARGET_REF = new BlueprintBlockRef(2, new BlockPos(4, 5, 6));
    private static final BlueprintBlockRef UNMAPPED_REF = new BlueprintBlockRef(3, new BlockPos(7, 8, 9));

    private static boolean mapperAvailable() {
        try {
            Class.forName(MAPPER);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static CompoundTag position(String slot, BlueprintBlockRef target) {
        var tag = new CompoundTag();
        tag.putString("slot", slot);
        tag.put("pos", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        tag.put(REF, BlueprintRefTags.write(target));
        return tag;
    }

    @Test void sanitizedCreateLinksAreRestoredByActualOneZeroThreeMapper() throws Exception {
        Assumptions.assumeTrue(mapperAvailable(), "Photomancy 1.0.3 is not on this test runtime");
        Method restore = Class.forName(MAPPER).getDeclaredMethod(
                "restore", CompoundTag.class, BlockPos.class, String.class, Function.class);
        restore.setAccessible(true);

        var raw = new CompoundTag();
        raw.put(REF, BlueprintRefTags.write(TARGET_REF));
        raw.put("TargetOffset", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        raw.putString("TargetDimension", "minecraft:the_nether");
        raw.putInt("TargetLine", 2);
        raw.putString("Source", "display config");
        var rawGauges = new ListTag();
        rawGauges.add(position("bottom_left", TARGET_REF));
        rawGauges.add(position("top_right", UNMAPPED_REF));
        raw.put("LinkedGauges", rawGauges);

        var rawPanel = new CompoundTag();
        var targeting = new ListTag();
        targeting.add(position("top_left", TARGET_REF));
        targeting.add(position("top_right", UNMAPPED_REF));
        rawPanel.put("Targeting", targeting);
        var targetedBy = new ListTag();
        for (BlueprintBlockRef ref : new BlueprintBlockRef[]{TARGET_REF, UNMAPPED_REF}) {
            var connection = new CompoundTag();
            connection.putInt("amount", 3);
            connection.putInt("arrow_bending", 2);
            connection.put("position", position("bottom_right", ref));
            targetedBy.add(connection);
        }
        rawPanel.put("TargetedBy", targetedBy);
        rawPanel.put("PairPos", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        rawPanel.putString("PairSlot", "bottom_left");
        rawPanel.put(REF, BlueprintRefTags.write(TARGET_REF));
        raw.put("top_left", rawPanel);

        var safe = new CompoundTag();
        safe.put("TargetOffset", NbtUtils.writeBlockPos(new BlockPos(12, 34, 56)));
        safe.putString("TargetDimension", "minecraft:the_nether");
        safe.putInt("TargetLine", 2);
        safe.putString("Source", "display config");
        var safePanel = new CompoundTag();
        safePanel.putString("RecipeAddress", "keep");
        safe.put("top_left", safePanel);

        CreateLinkTags.merge(raw, safe);
        Function<BlueprintBlockRef, BlockPos> mapping = ref -> ref.equals(TARGET_REF) ? TARGET : null;
        restore.invoke(null, safe, SOURCE, "minecraft:overworld", mapping);

        assertFalse(safe.contains(REF));
        assertEquals(NbtUtils.writeBlockPos(new BlockPos(
                TARGET.getX() - SOURCE.getX(), TARGET.getY() - SOURCE.getY(), TARGET.getZ() - SOURCE.getZ())),
                safe.get("TargetOffset"));
        assertEquals("minecraft:overworld", safe.getString("TargetDimension"));
        assertEquals(2, safe.getInt("TargetLine"));
        assertEquals("display config", safe.getString("Source"));

        var gauges = safe.getList("LinkedGauges", 10);
        assertEquals(1, gauges.size());
        assertEquals(NbtUtils.writeBlockPos(TARGET), gauges.getCompound(0).get("pos"));
        assertEquals("bottom_left", gauges.getCompound(0).getString("slot"));
        assertFalse(gauges.getCompound(0).contains(REF));

        var panel = safe.getCompound("top_left");
        assertEquals("keep", panel.getString("RecipeAddress"));
        var restoredTargeting = panel.getList("Targeting", 10);
        assertEquals(1, restoredTargeting.size());
        assertEquals(NbtUtils.writeBlockPos(TARGET), restoredTargeting.getCompound(0).get("pos"));
        var restoredConnections = panel.getList("TargetedBy", 10);
        assertEquals(1, restoredConnections.size());
        assertEquals(3, restoredConnections.getCompound(0).getInt("amount"));
        assertEquals(2, restoredConnections.getCompound(0).getInt("arrow_bending"));
        assertEquals(NbtUtils.writeBlockPos(TARGET), restoredConnections.getCompound(0).getCompound("position").get("pos"));
        assertFalse(restoredConnections.getCompound(0).getCompound("position").contains(REF));
        assertEquals(NbtUtils.writeBlockPos(TARGET), panel.get("PairPos"));
        assertEquals("bottom_left", panel.getString("PairSlot"));
        assertFalse(panel.contains(REF));
    }
}
