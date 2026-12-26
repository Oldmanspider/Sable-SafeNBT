package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintBlockRef;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.*;

/** Identity and ownership only. The Simulated/Photomancy mappers still do all physics work. */
final class MechanicalParts {
    static final String BEARINGS = "sable_schematic_api:simulated/swivel_bearing";
    static final String GOAL = "sable_schematic_api:spring_goal_ref";
    static final String DISCONNECT = "sable_schematic_api:swivel_bearing_disconnect";
    enum Kind {
        BEARING("swivel_bearing", false), PLATE("swivel_bearing_link_block", true),
        SPRING("spring", true), DOCK("docking_connector", false), PAIRED("paired_docking_connector", true);
        final ResourceLocation id;
        final boolean auxiliary;
        Kind(String path, boolean auxiliary) {
            this.id = ResourceLocation.fromNamespaceAndPath("simulated", path);
            this.auxiliary = auxiliary;
        }
    }

    private static final Map<ResourceLocation,Kind> IDS = new HashMap<>();
    static { for (Kind k : Kind.values()) IDS.put(k.id, k); }

    static Kind kind(BlockState state) {
        return IDS.get(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    static boolean auxiliary(BlockState state) {
        Kind kind = kind(state);
        return kind != null && kind.auxiliary;
    }

    private record End(Kind kind, Direction facing, boolean active, UUID body, BlueprintBlockRef partner) {}
    private final Map<BlueprintBlockRef, End> ends = new HashMap<>();
    private final Set<Integer> deferredOnly = new HashSet<>();

    void deferBody(int id) { deferredOnly.add(id); }
    Set<Integer> deferredBodies() { return Set.copyOf(deferredOnly); }

    static BlueprintBlockRef reference(CompoundTag root, String key) {
        var target = BlueprintRefTags.read(root, key).orElseThrow(Guard::invalid);
        if (!BlueprintRefTags.write(target).equals(root.get(key))) throw Guard.invalid();
        return target;
    }

    static boolean paysSpring(BlueprintBlockRef here, BlueprintBlockRef there) {
        if (here.equals(there)) throw Guard.invalid();
        int order = Integer.compare(here.subLevelId(), there.subLevelId());
        return order != 0 ? order < 0 : here.localPos().compareTo(there.localPos()) < 0;
    }

    static boolean springController(CompoundTag tag) {
        if (tag == null || !(tag.get("Controller") instanceof ByteTag value)
                || (value.getAsByte() & ~1) != 0) throw Rejection.PART.error();
        return value.getAsByte() == 1;
    }

    void record(Kind kind, int bodyId, UUID uuid, BlockPos pos, BlockState state, CompoundTag safe) {
        if (!state.hasProperty(BlockStateProperties.FACING)) throw Guard.invalid();
        Direction facing = state.getValue(BlockStateProperties.FACING);
        var ref = new BlueprintBlockRef(bodyId, pos);
        boolean active = false;
        BlueprintBlockRef partner = null;
        switch (kind) {
            case SPRING -> {
                active = springController(safe);
                if (!safe.contains("DesiredLength", Tag.TAG_ANY_NUMERIC)) throw Rejection.PART.error();
                double length = safe.getDouble("DesiredLength");
                if (!Double.isFinite(length) || length < 1 || length > 9) throw Rejection.PART.error();
                if (!safe.contains(GOAL)) throw Rejection.PART.error();
                partner = reference(safe, GOAL);
                if (partner.subLevelId() != bodyId && !safe.getBoolean("sable_schematic_api:spring_goal_has_sub_level"))
                    throw Rejection.PART.error();
            }
            case BEARING -> {
                var property = state.getBlock().getStateDefinition().getProperty("assembled");
                active = property != null && Boolean.TRUE.equals(state.getValue(property))
                        && safe != null && !safe.getBoolean(DISCONNECT);
            }
            case PLATE -> { if (safe == null) throw Rejection.PART.error(); }
            case DOCK -> active = state.getValue(BlockStateProperties.POWERED);
            case PAIRED -> partner = new BlueprintBlockRef(bodyId, pos.relative(facing));
        }
        add(ref, kind, facing, active, uuid, partner);
    }

    void add(BlueprintBlockRef ref, Kind kind, Direction facing, boolean active, UUID uuid, BlueprintBlockRef partner) {
        if (ends.putIfAbsent(ref, new End(kind, facing, active, uuid, partner)) != null) throw Guard.invalid();
    }

    void verify(CompoundTag extra) {
        Set<BlueprintBlockRef> plates = new HashSet<>(), parents = new HashSet<>();
        if (extra.contains(BEARINGS)) {
            if (!extra.contains(BEARINGS, Tag.TAG_COMPOUND)) throw Guard.invalid();
            var group = extra.getCompound(BEARINGS);
            for (Tag tag : BlockFilter.entries(group, "links")) {
                var link = (CompoundTag) tag;
                var parent = reference(link, "bearing_ref");
                var plate = reference(link, "plate_ref");
                End a = ends.get(parent), b = ends.get(plate);
                if (a == null || a.kind != Kind.BEARING || !a.active || b == null || b.kind != Kind.PLATE
                        || parent.subLevelId() == plate.subLevelId() || a.body.equals(b.body)
                        || !link.hasUUID("attached_sub_level_uuid") || !b.body.equals(link.getUUID("attached_sub_level_uuid"))
                        || !parents.add(parent) || !plates.add(plate)) throw Rejection.PART.error();
            }
        }
        ends.forEach((ref, end) -> {
            switch (end.kind) {
                case PLATE -> { if (!plates.contains(ref)) throw Rejection.PART.error(); }
                case SPRING -> {
                    End other = ends.get(end.partner);
                    if (other == null || other.kind != Kind.SPRING || !ref.equals(other.partner)
                            || other.active == end.active) throw Rejection.PART.error();
                }
                case PAIRED -> {
                    End owner = ends.get(end.partner);
                    if (owner == null || owner.kind != Kind.DOCK || !owner.active || owner.facing != end.facing.getOpposite()
                            || !end.body.equals(owner.body)) throw Rejection.PART.error();
                }
                default -> { } // Unpaired main blocks remain legal and retain their normal cost.
            }
        });
    }
}
