package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MapperLinksTest {
    static final String SPRING = "dev.rew1nd.sableschematicapi.compat.simulated.SpringBlueprintMapper";
    static final String CREATE_LINK = "dev.rew1nd.sableschematicapi.compat.create.CreateLinkMapper";
    static final String KEY = "sable_schematic_api:spring_goal_ref";
    static final String CREATE_KEY = "sable_schematic_api:link_target";
    final BlueprintBlockRef a = new BlueprintBlockRef(1, new BlockPos(0, 4, 0));
    final BlueprintBlockRef b = new BlueprintBlockRef(2, new BlockPos(1, 0, 3));
    final MapperLinks links = new MapperLinks();

    private CompoundTag at(BlueprintBlockRef target) {
        var tag = new CompoundTag();
        tag.put(KEY, BlueprintRefTags.write(target));
        tag.putString("Unrelated", "not mapper state");
        return tag;
    }

    private CompoundTag position(String slot, BlueprintBlockRef target) {
        var tag = new CompoundTag();
        tag.putString("slot", slot);
        tag.put("pos", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        if (target != null) tag.put(CREATE_KEY, BlueprintRefTags.write(target));
        return tag;
    }

    private CompoundTag connection(BlueprintBlockRef target, int amount) {
        var connection = new CompoundTag();
        connection.putInt("amount", amount);
        connection.putInt("arrow_bending", 2);
        connection.putString("ignored", "not mapped");
        var position = position("bottom_right", target);
        connection.put("position", position);
        return connection;
    }

    @Test void rebuildOnlyValidatedReferences() {
        var safe = new CompoundTag();
        safe.putLong("Goal", 123L);
        safe.putBoolean("CreateConfig", true);
        var raw = at(b);
        links.mergeKnown(SPRING, a, raw, safe);
        links.mergeKnown(SPRING, b, at(a), new CompoundTag());
        links.verify();
        assertEquals(b, BlueprintRefTags.read(safe, KEY).orElseThrow());
        assertFalse(safe.contains("Goal"));
        assertFalse(safe.contains("Unrelated"));
        assertTrue(safe.getBoolean("CreateConfig"));
        assertTrue(raw.contains("Unrelated"));
    }

    @Test void noBlanketTrustForThirdPartyMappers() {
        var safe = new CompoundTag();
        links.mergeKnown("thirdparty.SpringBlueprintMapper", a, at(b), safe);
        assertTrue(safe.isEmpty());
    }

    @Test void mapperRemovalBeatsWriterOutput() {
        var safe = new CompoundTag();
        safe.putString("Strand", "old-world");
        safe.putString("CreateConfig", "retained");
        links.mergeKnown("dev.rew1nd.sableschematicapi.compat.simulated.RopeStrandBlueprintMapper", a, at(b), safe);
        assertFalse(safe.contains("Strand"));
        assertEquals("retained", safe.getString("CreateConfig"));
    }

    @Test void refuseBrokenOrNonCanonicalLinks() {
        var extended = at(b);
        extended.getCompound(KEY).putBoolean("unexpected", true);
        assertThrows(IllegalArgumentException.class, () -> links.mergeKnown(SPRING, a, extended, new CompoundTag()));
        assertThrows(IllegalArgumentException.class, () -> links.mergeKnown(SPRING, a, at(a), new CompoundTag()));
        links.mergeKnown(SPRING, a, at(b), new CompoundTag());
        assertThrows(IllegalArgumentException.class, links::verify);
    }

    @Test void createDisplayLinkUsesCanonicalTargetInsteadOfRawCoordinates() {
        var raw = new CompoundTag();
        raw.put(CREATE_KEY, BlueprintRefTags.write(b));
        raw.put("TargetOffset", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        raw.putString("TargetDimension", "minecraft:the_nether");
        raw.putInt("TargetLine", 2);
        raw.putString("Source", "display config");
        var rawClick = new CompoundTag();
        rawClick.put("selected_pos", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        rawClick.putString("selected_dim", "minecraft:the_nether");
        var rawComponents = new CompoundTag();
        rawComponents.put("create:click_to_link_data", rawClick);
        rawComponents.putString("unrelated", "not copied");
        raw.put("components", rawComponents);

        var safe = new CompoundTag();
        safe.put(CREATE_KEY, BlueprintRefTags.write(a));
        safe.put("TargetOffset", NbtUtils.writeBlockPos(new BlockPos(12, 34, 56)));
        safe.putString("TargetDimension", "minecraft:the_nether");
        safe.putInt("TargetLine", 2);
        safe.putString("Source", "display config");

        links.mergeKnown(CREATE_LINK, a, raw, safe);

        assertEquals(BlueprintRefTags.write(b), safe.get(CREATE_KEY));
        assertFalse(safe.contains("TargetOffset"));
        assertEquals("", safe.getString("TargetDimension"));
        assertEquals(2, safe.getInt("TargetLine"));
        assertEquals("display config", safe.getString("Source"));
        var safeClick = safe.getCompound("components").getCompound("create:click_to_link_data");
        assertEquals(NbtUtils.writeBlockPos(BlockPos.ZERO), safeClick.get("selected_pos"));
        assertEquals("minecraft:overworld", safeClick.getString("selected_dim"));
        assertFalse(safe.getCompound("components").contains("unrelated"));
        assertTrue(raw.contains("TargetOffset"));
        assertTrue(raw.contains("TargetDimension", net.minecraft.nbt.Tag.TAG_STRING));
    }

    @Test void createLinkDropsLegacyOrUnmarkedCoordinates() {
        var raw = new CompoundTag();
        raw.put("TargetOffset", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        raw.putString("Source", "display config");
        var rawClick = new CompoundTag();
        rawClick.put("selected_pos", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        rawClick.putString("selected_dim", "minecraft:the_nether");
        var rawComponents = new CompoundTag();
        rawComponents.put("create:click_to_link_data", rawClick);
        raw.put("components", rawComponents);

        var safe = new CompoundTag();
        safe.put("TargetOffset", NbtUtils.writeBlockPos(new BlockPos(12, 34, 56)));
        safe.putString("TargetDimension", "minecraft:the_end");
        safe.putString("Source", "display config");
        var safeComponents = new CompoundTag();
        safeComponents.put("create:click_to_link_data", rawClick.copy());
        safeComponents.putString("minecraft:custom_name", "keep other component");
        safe.put("components", safeComponents);
        safe.put("top_left", new CompoundTag());

        links.mergeKnown(CREATE_LINK, a, raw, safe);

        assertFalse(safe.contains(CREATE_KEY));
        assertFalse(safe.contains("TargetOffset"));
        assertFalse(safe.contains("TargetDimension"));
        assertEquals("display config", safe.getString("Source"));
        assertFalse(safe.getCompound("components").contains("create:click_to_link_data"));
        assertEquals("keep other component", safe.getCompound("components").getString("minecraft:custom_name"));
        assertFalse(safe.getCompound("top_left").contains(CREATE_KEY));
    }

    @Test void createLinkRebuildsOnlyCanonicalPanelAndGaugeTopology() {
        var raw = new CompoundTag();
        var gauges = new ListTag();
        gauges.add(position("bottom_left", b));
        gauges.add(position("top_right", null));
        raw.put("LinkedGauges", gauges);

        var rawPanel = new CompoundTag();
        var targeting = new ListTag();
        targeting.add(position("top_left", b));
        targeting.add(position("top_right", null));
        rawPanel.put("Targeting", targeting);
        for (String key : new String[]{"TargetedBy", "TargetedByLinks", "TargetedByExtra"}) {
            var connections = new ListTag();
            connections.add(connection(b, 3));
            connections.add(connection(null, 9));
            rawPanel.put(key, connections);
        }
        rawPanel.put("PairPos", NbtUtils.writeBlockPos(new BlockPos(900, 80, -400)));
        rawPanel.putString("PairSlot", "bottom_left");
        rawPanel.put(CREATE_KEY, BlueprintRefTags.write(b));
        raw.put("top_left", rawPanel);

        var rawBottomRight = new CompoundTag();
        rawBottomRight.put(CREATE_KEY, BlueprintRefTags.write(b));
        rawBottomRight.put("PairPos", NbtUtils.writeBlockPos(new BlockPos(1, 2, 3)));
        raw.put("bottom_right", rawBottomRight);

        var safe = new CompoundTag();
        safe.put("TargetOffset", NbtUtils.writeBlockPos(new BlockPos(12, 34, 56)));
        safe.put("LinkedGauges", gauges.copy());
        var safePanel = new CompoundTag();
        safePanel.putString("RecipeAddress", "keep");
        safePanel.putInt("FilterAmount", 5);
        safePanel.put("Targeting", targeting.copy());
        safePanel.put("PairPos", NbtUtils.writeBlockPos(new BlockPos(12, 34, 56)));
        safePanel.putString("PairSlot", "old");
        safePanel.put(CREATE_KEY, BlueprintRefTags.write(a));
        safe.put("top_left", safePanel);
        safe.putString("id", "create:factory_panel");

        links.mergeKnown(CREATE_LINK, a, raw, safe);
        links.mergeKnown(CREATE_LINK, a, raw, safe); // both mapper slots may resolve to the same instance

        assertFalse(safe.contains("TargetOffset"));
        assertEquals("create:factory_panel", safe.getString("id"));
        var safeGauges = safe.getList("LinkedGauges", 10);
        assertEquals(1, safeGauges.size());
        assertEquals(BlueprintRefTags.write(b), safeGauges.getCompound(0).get(CREATE_KEY));
        assertEquals("bottom_left", safeGauges.getCompound(0).getString("slot"));
        assertFalse(safeGauges.getCompound(0).contains("pos"));
        assertFalse(safe.contains("bottom_right"));

        var panel = safe.getCompound("top_left");
        assertEquals("keep", panel.getString("RecipeAddress"));
        assertEquals(5, panel.getInt("FilterAmount"));
        var safeTargeting = panel.getList("Targeting", 10);
        assertEquals(1, safeTargeting.size());
        assertEquals(BlueprintRefTags.write(b), safeTargeting.getCompound(0).get(CREATE_KEY));
        assertEquals("top_left", safeTargeting.getCompound(0).getString("slot"));
        assertFalse(safeTargeting.getCompound(0).contains("pos"));
        for (String key : new String[]{"TargetedBy", "TargetedByLinks", "TargetedByExtra"}) {
            var safeConnections = panel.getList(key, 10);
            assertEquals(1, safeConnections.size());
            var safeConnection = safeConnections.getCompound(0);
            assertEquals(3, safeConnection.getInt("amount"));
            assertEquals(2, safeConnection.getInt("arrow_bending"));
            assertFalse(safeConnection.contains("ignored"));
            var safePosition = safeConnection.getCompound("position");
            assertEquals("bottom_right", safePosition.getString("slot"));
            assertEquals(BlueprintRefTags.write(b), safePosition.get(CREATE_KEY));
            assertFalse(safePosition.contains("pos"));
        }
        assertEquals(BlueprintRefTags.write(b), panel.get(CREATE_KEY));
        assertEquals(NbtUtils.writeBlockPos(BlockPos.ZERO), panel.get("PairPos"));
        assertEquals("bottom_left", panel.getString("PairSlot"));
        assertTrue(rawPanel.contains("Targeting"));
    }

    @Test void createLinkRejectsNonCanonicalMarkersAtAnyKnownDepth() {
        var canonical = at(b);
        var extended = canonical.getCompound(KEY);
        extended.putBoolean("unexpected", true);

        var topLevel = new CompoundTag();
        topLevel.put(CREATE_KEY, extended);
        assertThrows(IllegalArgumentException.class, () -> links.mergeKnown(CREATE_LINK, a, topLevel, new CompoundTag()));

        var gaugeRaw = new CompoundTag();
        var gauges = new ListTag();
        var gauge = position("top_left", b);
        gauge.put(CREATE_KEY, extended);
        gauges.add(gauge);
        gaugeRaw.put("LinkedGauges", gauges);
        assertThrows(IllegalArgumentException.class, () -> links.mergeKnown(CREATE_LINK, a, gaugeRaw, new CompoundTag()));

        var panelRaw = new CompoundTag();
        var connections = new ListTag();
        var connection = connection(b, 1);
        connection.getCompound("position").put(CREATE_KEY, extended);
        connections.add(connection);
        panelRaw.put("TargetedBy", connections);
        var connectionRaw = new CompoundTag();
        connectionRaw.put("top_left", panelRaw);
        var connectionSafe = new CompoundTag();
        connectionSafe.put("top_left", new CompoundTag());
        assertThrows(IllegalArgumentException.class, () -> links.mergeKnown(CREATE_LINK, a, connectionRaw, connectionSafe));
    }
}
