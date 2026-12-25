package dev.sablesafe;

import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.EntityData;
import dev.sablesafe.mixin.ContraptionTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import org.joml.Vector3d;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.function.Predicate;

/** Per print plan. Never install a replacement for a third-party entity mapper. */
final class EntityFilter {
    private final int flags;
    private final Predicate<EntityType<?>> dynamicType;
    private int structures, others;

    EntityFilter(int flags, ServerLevel level) {
        this(flags, new Predicate<>() {
            private BlueprintPlaceSession session;
            @Override public boolean test(EntityType<?> type) {
                if (session == null) session = new BlueprintPlaceSession(level, new Vector3d(), new CompoundTag());
                return ContraptionTypes.dynamic(session, type);
            }
        });
    }

    EntityFilter(int flags, Predicate<EntityType<?>> dynamicType) {
        this.flags = flags;
        this.dynamicType = dynamicType;
    }

    // Filter before SubLevelData copies the retained tags. Disabled records never reach pricing.
    List<EntityData> select(List<EntityData> source) {
        if (source.isEmpty()) return source;
        List<EntityData> kept = null;
        for (int i = 0; i < source.size(); i++) {
            var e = source.get(i);
            if (!keep(e.tag(), false)) {
                if (kept == null) kept = i == 0 ? new ArrayList<>() : new ArrayList<>(source.subList(0, i));
            } else if (kept != null) kept.add(e);
        }
        return kept == null ? source : kept;
    }

    // Normal Create glue lives in Photomancy's sidecar. Do not manufacture entities from it.
    private static boolean glue(String id) {
        return "create:super_glue".equals(id) || "simulated:honey_glue".equals(id);
    }

    private static boolean validBounds(CompoundTag tag) {
        var from = tag.getList("From", Tag.TAG_DOUBLE);
        var to = tag.getList("To", Tag.TAG_DOUBLE);
        if (from.size() != 3 || to.size() != 3) return false;
        for (int i = 0; i < 3; i++) {
            double size = to.getDouble(i) - from.getDouble(i);
            if (!Double.isFinite(size) || size <= 0) return false;
        }
        return true;
    }

    private void skip(boolean dynamic) {
        if (dynamic) structures++; else others++;
    }

    private boolean keep(CompoundTag tag, boolean passenger) {
        String id = tag.getString("id");
        if (!passenger && (flags & Rules.OTHER) == 0 && glue(id)) {
            var type = EntityType.byString(id).orElse(null);
            if (type != null && id.equals(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString())
                    && !tag.contains("Contraption") && validBounds(tag)) return true;
            skip(false);
            return false;
        }
        if ((flags & (Rules.DYNAMIC | Rules.OTHER)) == 0) {
            // Do not instantiate disabled entities just to classify them for a notice.
            skip(tag.contains("Contraption", Tag.TAG_COMPOUND));
            return false;
        }
        var type = EntityType.byString(id).orElse(null);
        boolean dynamic = type != null && dynamicType.test(type);
        // Upstream only quotes top-level contraptions. Never promote a removed parent's passengers.
        if (type == null || (dynamic && passenger) || (flags & (dynamic ? Rules.DYNAMIC : Rules.OTHER)) == 0) {
            skip(dynamic || (type == null && tag.contains("Contraption")));
            return false;
        }
        if (dynamic ? !tag.contains("Contraption", Tag.TAG_COMPOUND) : tag.contains("Contraption"))
            throw Guard.invalid();
        return true;
    }

    // Entity.Passengers are nested entities. Contraption.Passengers are UUID -> seat index mappings.
    void filterPassengers(CompoundTag tag, int depth) {
        if (depth == 0 && (flags & Rules.OTHER) == 0 && glue(tag.getString("id"))) {
            // Only the relative box is needed. Photomancy writes Pos at placement. Never admit riders via glue.
            tag.getAllKeys().removeIf(key -> !key.equals("id") && !key.equals("From") && !key.equals("To"));
            return;
        }
        if ((flags & Rules.OTHER) == 0 && tag.contains("Contraption"))
            tag.getCompound("Contraption").remove("Passengers");
        if (!tag.contains("Passengers")) return;
        var list = BlockFilter.entries(tag, "Passengers");
        if ((flags & Rules.OTHER) == 0) {
            // No nested structure can be priced, and ordinary passengers are disabled.
            for (var child : list) skip(((CompoundTag)child).contains("Contraption", Tag.TAG_COMPOUND));
            tag.remove("Passengers");
            return;
        }
        int retained = 0;
        for (int i = 0; i < list.size(); i++) {
            var child = list.getCompound(i);
            if (!keep(child, true)) continue;
            if (depth >= 32) throw Guard.invalid();
            filterPassengers(child, depth + 1);
            if (i != retained) list.set(retained, child);
            retained++;
        }
        if (retained == 0) tag.remove("Passengers");
        else while (list.size() > retained) list.remove(list.size() - 1);
    }

    boolean skipped() { return structures != 0 || others != 0; }

    String notice(int blocks) {
        if (blocks == 0 && !skipped()) return "";
        var text = new StringJoiner("、", "已自动跳过 ", "");
        if (blocks > 0) text.add(blocks + " 个无物品形式的方块");
        if (structures > 0) text.add(structures + " 个动态结构");
        if (others > 0) text.add(others + " 个其他实体");
        return text.toString();
    }
}
