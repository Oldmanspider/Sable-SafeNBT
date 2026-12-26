package dev.sablesafe.test;

import com.electronwill.nightconfig.core.CommentedConfig;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.survival.BlueprintBuildProgress;
import dev.rew1nd.sableschematicapi.survival.BlueprintPayloads;
import dev.rew1nd.sableschematicapi.survival.filmprinter.BlueprintMaterialQuoteCompiler;
import dev.rew1nd.sableschematicapi.api.blueprint.BlueprintPlaceSession;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.BlueprintSummary;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.operation.*;
import dev.ryanhcode.sable.companion.math.*;
import dev.sablesafe.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.joml.Vector3d;
import java.io.ByteArrayOutputStream;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Only the disposable launcher's isolated JVM uses this in-memory config and vanilla block palette. */
public final class SnapshotFixture {
    private static SableBlueprint source(int size) {
        var blocks = new ArrayList<SableBlueprint.BlockData>(size);
        for (int i = 0; i < size; i++) blocks.add(new SableBlueprint.BlockData(new BlockPos(i%400, i/400, 0), i%10 == 0 ? 1 : 0, -1));
        var body = new SableBlueprint.SubLevelData(0, new UUID(0,1), new Pose3d(), new BoundingBox3i(0,0,0,399,250,0),
                BlockPos.ZERO, List.of(Blocks.STONE.defaultBlockState(), Blocks.END_PORTAL.defaultBlockState()),
                blocks, List.of(), List.of(), new CompoundTag(), "offline");
        return new SableBlueprint(new Vector3d(), new BoundingBox3d(0,0,0,400,251,1), List.of(body),new CompoundTag());
    }

    private static void entityRoundTrip(ServerLevel level) throws Exception {
        var base = source(10);
        var b = base.subLevels().getFirst();
        var contraption = new CompoundTag(); contraption.putString("id", "create:contraption");
        contraption.put("Contraption", new CompoundTag());
        var mob = new CompoundTag(); mob.putString("id", "minecraft:pig");
        var ordinary = new SableBlueprint.SubLevelData(b.id(), b.sourceUuid(), b.relativePose(), b.localBounds(),
                b.blocksOrigin(), b.blockPalette(), b.blocks(), b.blockEntities(), List.of(
                    new SableBlueprint.EntityData(new Vector3d(), contraption),
                    new SableBlueprint.EntityData(new Vector3d(1,0,0), mob)), b.extraData(), b.name());
        var original = new SableBlueprint(base.origin(),base.rootBounds(),List.of(ordinary),new CompoundTag());
        var withoutGlue = Guard.prepare(level,original);
        assertTrue(withoutGlue.subLevels().getFirst().entities().isEmpty());
        assertEquals(Guard.fingerprint(Guard.prepare(level,base)),Guard.fingerprint(withoutGlue));
        assertEquals(2,original.subLevels().getFirst().entities().size());
        // Disposable JVM only: stand-in registry entries, real Catnip representation, no game world.
        var registry = (MappedRegistry<EntityType<?>>)BuiltInRegistries.ENTITY_TYPE;
        registry.unfreeze();
        for (var key : List.of("create:super_glue", "simulated:honey_glue", "other:honey_glue"))
            Registry.register(registry, ResourceLocation.parse(key),EntityType.Builder.createNothing(MobCategory.MISC).noSave().build(key));
        registry.freeze();
        var honey = new CompoundTag(); honey.putString("id","simulated:honey_glue");
        honey.put("From",VecHelper.writeNBT(new Vec3(-1,0,-0.5)));
        honey.put("To",VecHelper.writeNBT(new Vec3(1,1,0.5)));
        var glue = honey.copy(); glue.putString("id","create:super_glue");
        assertEquals(2.0,com.simibubi.create.content.contraptions.glue.SuperGlueEntity.readBoundingBox(glue).getXsize());
        var riders = new ListTag(); riders.add(mob.copy()); honey.put("Passengers",riders);
        honey.putString("CustomName","not part of the attachment");
        var other = glue.copy(); other.putString("id","other:honey_glue");
        var broken = glue.copy(); broken.remove("To");
        var disguised = honey.copy(); disguised.put("Contraption",new CompoundTag());
        var withEntities = new SableBlueprint.SubLevelData(b.id(), b.sourceUuid(), b.relativePose(), b.localBounds(),
                b.blocksOrigin(), b.blockPalette(), b.blocks(), b.blockEntities(), List.of(
                    new SableBlueprint.EntityData(new Vector3d(), contraption),
                    new SableBlueprint.EntityData(new Vector3d(2,0,0), honey),
                    new SableBlueprint.EntityData(new Vector3d(5,0,0), glue),
                    new SableBlueprint.EntityData(new Vector3d(), other),
                    new SableBlueprint.EntityData(new Vector3d(), broken),
                    new SableBlueprint.EntityData(new Vector3d(), disguised),
                    new SableBlueprint.EntityData(new Vector3d(1,0,0), mob)), b.extraData(), b.name());
        var extra = new CompoundTag(); var group = new CompoundTag(); var links = new ListTag();
        var link = new CompoundTag(); link.putInt("sub_level_id",0);
        link.put("From",VecHelper.writeNBT(new Vec3(6,0,0))); link.put("To",VecHelper.writeNBT(new Vec3(8,1,1)));
        links.add(link); group.put("glue",links); extra.put("sable_schematic_api:create/super_glue",group);
        var manuscript = new SableBlueprint(base.origin(),base.rootBounds(),List.of(withEntities),extra);
        var decoded = BlueprintPayloads.readCompressed(BlueprintPayloads.writeCompressed(manuscript));
        assertEquals(7, decoded.subLevels().getFirst().entities().size());
        var ready = Guard.prepare(level,decoded);
        assertEquals(9,ready.blockCount());
        var retained = ready.subLevels().getFirst().entities();
        assertEquals(2,retained.size());
        assertEquals("simulated:honey_glue",retained.getFirst().tag().getString("id"));
        assertEquals(Set.of("From","To","id"),retained.getFirst().tag().getAllKeys());
        assertEquals(honey.get("From"),retained.getFirst().tag().get("From"));
        assertEquals(honey.get("To"),retained.getFirst().tag().get("To"));
        assertEquals(glue, retained.getLast().tag());
        assertEquals(extra,ready.globalExtraData());
        assertTrue(Guard.skippedEntities(ready));
        assertEquals("Automatically skipped: 1 block with no item form, 1 contraption, 4 other entities (minecraft:end_portal ×1)", Guard.warning(ready));
        assertEquals("已自动跳过 1 个无物品形式的方块、1 个动态结构、4 个其他实体 (minecraft:end_portal ×1)", Guard.notice(ready).render("zh_cn"));
        assertEquals(Guard.warning(ready), Guard.notice(ready).render("fr_fr"));
        assertNotEquals(Guard.fingerprint(Guard.prepare(level,base)), Guard.fingerprint(ready));
        // The real film compiler must pass the filtered blueprint to its operation parsers too.
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var id = ResourceLocation.parse("test:entity_view");
        BlueprintPostProcessRegistry.registerParser(id, new BlueprintPostProcessOperationParser() {
            public ResourceLocation sidecarId() { return id; }
            public List<BlueprintPostProcessOperation> parse(BlueprintPlaceSession session, CompoundTag tag, SableBlueprint bp) {
                assertSame(ready, bp);
                assertEquals(retained, bp.subLevels().getFirst().entities());
                calls.incrementAndGet();
                return List.of();
            }
        });
        var compiler = new BlueprintMaterialQuoteCompiler(level, BlockPos.ZERO,ready);
        for (int i = 0; i < 20 && !compiler.isDone(); i++) compiler.step(3);
        assertTrue(compiler.isDone()); assertEquals(1, calls.get());
        var quote = compiler.result(); assertTrue(quote.admitted(), () -> quote.issue().toString());
        assertEquals(9, quote.requiredCount(new ItemStack(Items.STONE)));
        assertEquals(1,quote.lines().size());
        assertEquals(7,decoded.subLevels().getFirst().entities().size());
        assertEquals(honey,decoded.subLevels().getFirst().entities().get(1).tag());
    }

    private static SableBlueprint readFilm(CompoundTag root) throws Exception {
        var out = new ByteArrayOutputStream(); NbtIo.writeCompressed(root, out);
        return BlueprintPayloads.readCompressed(out.toByteArray());
    }

    private static void filmMarkerChecks(ServerLevel level, CompoundTag root, String fingerprint) throws Exception {
        var legacy = readFilm(root);
        assertNull(((Guard.Cache)legacy).sableSafe$expected());
        assertEquals(fingerprint, Guard.fingerprint(Guard.prepare(level, legacy)));
        String key = "sable_safenbt:projection_v1";
        for (var bad : List.of(IntTag.valueOf(1), StringTag.valueOf(""), StringTag.valueOf("short"),
                StringTag.valueOf("not-hex!".repeat(8)))) {
            var damaged = root.copy(); damaged.put(key,bad);
            // Exactly the decoder and summary calls made by BlueprintTableBlockEntity.uploadBlueprint.
            var decoded = readFilm(damaged);
            assertEquals(10, BlueprintSummary.of(decoded).blocks());
            assertNotNull(((Guard.Cache)decoded).sableSafe$expected());
            assertEquals("Cannot print: invalid or unsupported blueprint data.", Guard.check(level,decoded));
            assertThrows(IllegalArgumentException.class, () -> Guard.prepare(level, decoded));
            assertFalse(Guard.prepared(decoded));
        }
        var wrong = root.copy(); wrong.putString(key, (fingerprint.startsWith("0") ? "1" : "0") + fingerprint.substring(1));
        assertEquals(Guard.staleMessage(), Guard.check(level,readFilm(wrong)));
        assertFalse(root.contains(key));
    }

    public static void exercise(ServerLevel level) throws Exception {
        var field = SableSafeNBT.class.getDeclaredField("CONFIG"); field.setAccessible(true);
        var config = (ModConfigSpec) field.get(null);
        var ctor = Class.forName("net.neoforged.fml.config.LoadedConfig").getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var memory = (IConfigSpec.ILoadedConfig)ctor.newInstance(CommentedConfig.inMemory(), null, null);
        config.correct(memory.config()); config.acceptConfig(memory);
        String dynamicKey = "entities.allowDynamicStructures";
        assertEquals(Boolean.FALSE, memory.config().get(dynamicKey));
        String warning = memory.config().getComment(dynamicKey);
        assertTrue(warning.contains("刷物风险") && warning.contains("服主自行承担"));
        assertTrue(warning.contains("Item duplication") && warning.contains("your own risk"));
        memory.config().set(dynamicKey, true);
        config.correct(memory.config());
        assertEquals(Boolean.TRUE, memory.config().get(dynamicKey));
        memory.config().set(dynamicKey, false); config.acceptConfig(memory);
        var original = source(10);
        var ready = Guard.prepare(level, original);
        assertEquals(9, ready.blockCount()); assertEquals(10, original.blockCount());
        assertSame(ready, Guard.prepare(level, original)); assertSame(ready, Guard.prepare(level, ready));
        String fingerprint = Guard.fingerprint(ready);
        var progress = new BlueprintBuildProgress();
        BuildCheckpoint.prepare(level, original, progress, true);
        var restored = BlueprintBuildProgress.load(progress.save());
        assertSame(ready, BuildCheckpoint.prepare(level, original, restored, true));
        var root = original.save();
        filmMarkerChecks(level, root, fingerprint);
        try (var binding = new FilmBinding("source", fingerprint)) { FilmBinding.stamp(root, "source"); }
        var film = readFilm(root);
        assertEquals(fingerprint, ((Guard.Cache)film).sableSafe$expected());
        assertEquals(fingerprint, Guard.fingerprint(Guard.prepare(level, film)));
        memory.config().set("blocks.noItemBlockAction", "DENY"); config.acceptConfig(memory);
        assertFalse(Guard.prepared(ready));
        assertEquals(Guard.staleMessage(), assertThrows(IllegalArgumentException.class, () -> Guard.prepare(level, ready)).getMessage());
        assertEquals("Cannot print: the blueprint contains a block with no item form.", Guard.check(level, original));
        memory.config().set("blocks.noItemBlockAction", "SKIP"); config.acceptConfig(memory);
        var updated = Guard.prepare(level, original);
        var invalidate = Guard.class.getDeclaredMethod("invalidate"); invalidate.setAccessible(true); invalidate.invoke(null);
        assertFalse(Guard.prepared(updated));
        assertThrows(IllegalArgumentException.class, () -> Guard.prepare(level, updated));
        assertNotSame(updated, Guard.prepare(level, original));
        GaugeFixture.exercise(level);
        entityRoundTrip(level);
        for (int size : new int[]{1000, 10000, 100000}) {
            var bp = source(size);
            long start = System.nanoTime();
            var snapshot = Guard.prepare(level, bp);
            long cold = System.nanoTime() - start;
            assertEquals(size * 9 / 10, snapshot.blockCount());
            long hit = System.nanoTime();
            for (int i=0;i<1000;i++) assertSame(snapshot, Guard.prepare(level, bp));
            System.out.printf("preflight size=%d cold_us=%d 1000_hits_us=%d%n",size,cold / 1000,(System.nanoTime()-hit)/1000);
        }
    }
}
