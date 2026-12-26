package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MapperLinksTest {
    static final String SPRING = "dev.rew1nd.sableschematicapi.compat.simulated.SpringBlueprintMapper";
    static final String KEY = "sable_schematic_api:spring_goal_ref";
    final BlueprintBlockRef a = new BlueprintBlockRef(1, new BlockPos(0, 4, 0));
    final BlueprintBlockRef b = new BlueprintBlockRef(2, new BlockPos(1, 0, 3));
    final MapperLinks links = new MapperLinks();

    private CompoundTag at(BlueprintBlockRef target) {
        var tag = new CompoundTag();
        tag.put(KEY, BlueprintRefTags.write(target));
        tag.putString("Unrelated", "not mapper state");
        return tag;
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
}
