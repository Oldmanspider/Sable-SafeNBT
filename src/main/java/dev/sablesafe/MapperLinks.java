package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.api.blueprint.SableBlueprintBlockMapper;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.Map;

/** Photomancy 1.0.x has no field introspection. Only pass canonical local references to its mappers. */
final class MapperLinks {
    private static final String NS = "sable_schematic_api:";
    private static final String SPRING = NS + "spring_goal_ref", JOINT = NS + "universal_joint_link_ref";
    private static final String HAS_BODY = NS + "spring_goal_has_sub_level", DISCONNECT = NS + "swivel_bearing_disconnect";
    private static final String COMPAT = "dev.rew1nd.sableschematicapi.compat.";
    private record Link(String key, BlueprintBlockRef target) {}
    private final Map<BlueprintBlockRef, Link> links = new HashMap<>();

    void merge(SableBlueprintBlockMapper mapper, BlueprintBlockRef source, CompoundTag raw, CompoundTag safe) {
        if (mapper == null) return;
        mergeKnown(mapper.getClass().getName(), source, raw, safe);
    }

    void mergeKnown(String implementation, BlueprintBlockRef source, CompoundTag raw, CompoundTag safe) {
        switch (implementation) {
            case COMPAT + "simulated.SpringBlueprintMapper" -> {
                safe.remove("Goal");
                safe.remove("GoalSubLevel");
                if (link(SPRING, source, raw, safe)) copyFlag(raw, safe, HAS_BODY);
            }
            case COMPAT + "universalJoint.UniversalJointBlueprintMapper" -> {
                safe.remove("LinkedPos");
                safe.remove("LinkedSubLevel");
                link(JOINT, source, raw, safe);
            }
            case COMPAT + "simulated.SwivelBearingBlueprintMapper" -> {
                safe.remove("SubLevelID");
                safe.remove("SwivelPlate");
                safe.remove("ParentPos");
                safe.remove("parent");
                safe.remove("ParentSubLevelId");
                copyFlag(raw, safe, DISCONNECT);
            }
            case COMPAT + "simulated.RopeStrandBlueprintMapper" -> {
                safe.remove("OwnStrand");
                safe.remove("HasRopeAttached");
                safe.remove("Strand");
            }
            case COMPAT + "create.CreateLinkMapper" -> CreateLinkTags.merge(raw, safe);
            // Rope and wire topology is restored through upstream sidecar events.
            default -> { }
        }
    }

    private static void copyFlag(CompoundTag raw, CompoundTag safe, String key) {
        if (raw.contains(key, Tag.TAG_BYTE)) safe.putBoolean(key, raw.getBoolean(key));
    }

    private boolean link(String key, BlueprintBlockRef source, CompoundTag raw, CompoundTag safe) {
        if (!raw.contains(key)) return false;
        var target = BlueprintRefTags.read(raw, key).orElseThrow(Guard::invalid);
        var canonical = BlueprintRefTags.write(target);
        if (!canonical.equals(raw.get(key)) || source.equals(target)) throw Guard.invalid();
        var link = new Link(key, target);
        var previous = links.putIfAbsent(source, link);
        if (previous != null && !previous.equals(link)) throw Guard.invalid();
        safe.put(key, canonical);
        return true;
    }

    void verify() {
        links.forEach((from, link) -> {
            var back = links.get(link.target());
            if (back == null || !back.key().equals(link.key()) || !back.target().equals(from)) throw Guard.invalid();
        });
    }
}
