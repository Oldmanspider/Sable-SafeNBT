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
import java.util.Optional;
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
        var tag = rawPosition(slot, new BlockPos(900, 80, -400));
        tag.put(REF, BlueprintRefTags.write(target));
        return tag;
    }

    private static CompoundTag rawPosition(String slot, BlockPos pos) {
        var tag = new CompoundTag();
        tag.putString("slot", slot);
        tag.put("pos", NbtUtils.writeBlockPos(pos));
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
        var rawClick = new CompoundTag();
        rawClick.put("selected_pos", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        rawClick.putString("selected_dim", "minecraft:the_nether");
        var rawComponents = new CompoundTag();
        rawComponents.put("create:click_to_link_data", rawClick);
        raw.put("components", rawComponents);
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
        var restoredClick = safe.getCompound("components").getCompound("create:click_to_link_data");
        assertEquals(NbtUtils.writeBlockPos(TARGET), restoredClick.get("selected_pos"));
        assertEquals("minecraft:overworld", restoredClick.getString("selected_dim"));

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

    @Test void actualCaptureMarkersSurviveSanitizationAndRestore() throws Exception {
        Assumptions.assumeTrue(mapperAvailable(), "Photomancy 1.0.3 is not on this test runtime");
        Class<?> mapper = Class.forName(MAPPER);
        Method capture = mapper.getDeclaredMethod("capture", CompoundTag.class, BlockPos.class, Function.class);
        Method restore = mapper.getDeclaredMethod("restore", CompoundTag.class, BlockPos.class, String.class, Function.class);
        capture.setAccessible(true);
        restore.setAccessible(true);

        BlockPos originalSource = new BlockPos(40, 70, 10);
        BlockPos originalTarget = originalSource.offset(8, 0, 0);
        BlockPos outsideBlueprint = originalSource.offset(9, 0, 0);

        var raw = new CompoundTag();
        raw.put("TargetOffset", NbtUtils.writeBlockPos(originalTarget.subtract(originalSource)));
        raw.putString("TargetDimension", "minecraft:overworld");
        raw.putInt("TargetLine", 2);
        raw.putString("Source", "display config");
        var rawClick = new CompoundTag();
        rawClick.put("selected_pos", NbtUtils.writeBlockPos(originalTarget));
        rawClick.putString("selected_dim", "minecraft:overworld");
        var rawComponents = new CompoundTag();
        rawComponents.put("create:click_to_link_data", rawClick);
        raw.put("components", rawComponents);
        var gauges = new ListTag();
        gauges.add(rawPosition("bottom_left", originalTarget));
        gauges.add(rawPosition("top_right", outsideBlueprint));
        raw.put("LinkedGauges", gauges);

        var rawPanel = new CompoundTag();
        var targeting = new ListTag();
        targeting.add(rawPosition("top_left", originalTarget));
        targeting.add(rawPosition("top_right", outsideBlueprint));
        rawPanel.put("Targeting", targeting);
        var targetedBy = new ListTag();
        for (BlockPos pos : new BlockPos[]{originalTarget, outsideBlueprint}) {
            var connection = new CompoundTag();
            connection.putInt("amount", 3);
            connection.putInt("arrow_bending", 2);
            connection.put("position", rawPosition("bottom_right", pos));
            targetedBy.add(connection);
        }
        rawPanel.put("TargetedBy", targetedBy);
        rawPanel.put("PairPos", NbtUtils.writeBlockPos(originalTarget));
        rawPanel.putString("PairSlot", "bottom_left");
        raw.put("top_left", rawPanel);

        Function<BlockPos, Optional<BlueprintBlockRef>> lookup =
                pos -> pos.equals(originalTarget) ? Optional.of(TARGET_REF) : Optional.empty();
        capture.invoke(null, raw, originalSource, lookup);
        assertTrue(raw.contains(REF));
        assertTrue(raw.getCompound("top_left").contains(REF));
        assertEquals(BlueprintRefTags.write(TARGET_REF), raw.getList("LinkedGauges", 10).getCompound(0).get(REF));
        assertFalse(raw.getList("LinkedGauges", 10).getCompound(1).contains(REF));

        var safe = new CompoundTag();
        safe.putString("Source", "display config");
        safe.put("TargetOffset", NbtUtils.writeBlockPos(originalTarget.subtract(originalSource)));
        safe.putInt("TargetLine", 2);
        safe.put("components", rawComponents.copy());
        var safePanel = new CompoundTag();
        safePanel.putString("RecipeAddress", "keep");
        safe.put("top_left", safePanel);
        CreateLinkTags.merge(raw, safe);

        Function<BlueprintBlockRef, BlockPos> mapping = ref -> ref.equals(TARGET_REF) ? TARGET : null;
        restore.invoke(null, safe, SOURCE, "minecraft:overworld", mapping);

        assertEquals(NbtUtils.writeBlockPos(new BlockPos(
                TARGET.getX() - SOURCE.getX(), TARGET.getY() - SOURCE.getY(), TARGET.getZ() - SOURCE.getZ())),
                safe.get("TargetOffset"));
        assertEquals("minecraft:overworld", safe.getString("TargetDimension"));
        var restoredClick = safe.getCompound("components").getCompound("create:click_to_link_data");
        assertEquals(NbtUtils.writeBlockPos(TARGET), restoredClick.get("selected_pos"));
        assertEquals("minecraft:overworld", restoredClick.getString("selected_dim"));
        var restoredGauges = safe.getList("LinkedGauges", 10);
        assertEquals(1, restoredGauges.size());
        assertEquals(NbtUtils.writeBlockPos(TARGET), restoredGauges.getCompound(0).get("pos"));
        var panel = safe.getCompound("top_left");
        assertEquals("keep", panel.getString("RecipeAddress"));
        assertEquals(1, panel.getList("Targeting", 10).size());
        assertEquals(NbtUtils.writeBlockPos(TARGET), panel.getList("Targeting", 10).getCompound(0).get("pos"));
        assertEquals(1, panel.getList("TargetedBy", 10).size());
        assertEquals(NbtUtils.writeBlockPos(TARGET),
                panel.getList("TargetedBy", 10).getCompound(0).getCompound("position").get("pos"));
        assertEquals(NbtUtils.writeBlockPos(TARGET), panel.get("PairPos"));
        assertFalse(safe.contains(REF));
        assertFalse(panel.contains(REF));
    }

    @Test void actualRestoreDisconnectsUnmappedClickComponent() throws Exception {
        Assumptions.assumeTrue(mapperAvailable(), "Photomancy 1.0.3 is not on this test runtime");
        Class<?> mapper = Class.forName(MAPPER);
        Method restore = mapper.getDeclaredMethod("restore", CompoundTag.class, BlockPos.class, String.class, Function.class);
        restore.setAccessible(true);

        var raw = new CompoundTag();
        raw.put(REF, BlueprintRefTags.write(UNMAPPED_REF));
        raw.put("TargetOffset", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        raw.putString("TargetDimension", "minecraft:the_nether");
        var click = new CompoundTag();
        click.put("selected_pos", NbtUtils.writeBlockPos(new BlockPos(901, 81, -401)));
        click.putString("selected_dim", "minecraft:the_nether");
        var components = new CompoundTag();
        components.put("create:click_to_link_data", click);
        raw.put("components", components);
        raw.putString("Source", "display config");

        var safe = new CompoundTag();
        safe.put("TargetOffset", NbtUtils.writeBlockPos(new BlockPos(12, 34, 56)));
        safe.putString("TargetDimension", "minecraft:the_nether");
        safe.putString("Source", "display config");
        CreateLinkTags.merge(raw, safe);
        assertEquals("minecraft:overworld", safe.getCompound("components").getCompound("create:click_to_link_data").getString("selected_dim"));

        Function<BlueprintBlockRef, BlockPos> mapping = ref -> null;
        restore.invoke(null, safe, SOURCE, "minecraft:overworld", mapping);

        assertFalse(safe.contains(REF));
        assertFalse(safe.contains("TargetDimension"));
        assertEquals(NbtUtils.writeBlockPos(BlockPos.ZERO), safe.get("TargetOffset"));
        assertFalse(safe.getCompound("components").contains("create:click_to_link_data"));
        assertEquals("display config", safe.getString("Source"));
    }
}
