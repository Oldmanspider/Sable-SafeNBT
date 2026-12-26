package dev.sablesafe;

import com.simibubi.create.content.logistics.factoryBoard.*;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlock.PanelSlot;
import dev.rew1nd.sableschematicapi.api.blueprint.*;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.*;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import dev.ryanhcode.sable.companion.math.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.createmod.catnip.codecs.CatnipCodecUtils;
import net.createmod.catnip.nbt.NBTHelper;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Vector3d;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objenesis.ObjenesisStd;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Photomancy's actual capture and restore callbacks, with in-memory level and plot stand-ins. */
class GaugeLinksTest {
    static final BlockPos OLD = new BlockPos(80,60,50), NEW = new BlockPos(500,40,10);
    static final BlockPos LOCAL = new BlockPos(2,0,0);
    static final UUID UUID1 = new UUID(0,1);
    static final String FACTORY = "create:factory_panel", DISPLAY = "create:display_link";
    static final ObjenesisStd OBJ = new ObjenesisStd();
    static SableBlueprintBlockMapper mapper;
    static RegistryAccess registries;
    static ServerLevel level;
    static BlueprintBlockSaveContext save;
    static BlueprintBlockPlaceContext place;
    static GaugeLinks gauges;

    @BeforeAll static void setup() throws Exception {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        var ctor = Class.forName("dev.rew1nd.sableschematicapi.compat.create.CreateLinkMapper").getDeclaredConstructor();
        ctor.setAccessible(true); mapper = (SableBlueprintBlockMapper)ctor.newInstance();
        registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        level = OBJ.newInstance(ServerLevel.class);
        var dim = Level.class.getDeclaredField("dimension"); dim.setAccessible(true); dim.set(level,Level.NETHER);
        var access = Level.class.getDeclaredField("registryAccess"); access.setAccessible(true); access.set(level,registries);
        var sub = OBJ.newInstance(ServerSubLevel.class);
        var session = new BlueprintSaveSession(level,new Vector3d(),new BoundingBox3d());
        var frame = new SubLevelSaveFrame(7,UUID1,sub,new BoundingBox3i(80,60,50,84,60,50),OLD,new Pose3d());
        session.addFrame(frame);
        var state = Blocks.STONE.defaultBlockState();
        save = new BlueprintBlockSaveContext(session,frame,OLD,BlockPos.ZERO,state,null);
        var placed = new BlueprintPlaceSession(level,new Vector3d(),new CompoundTag());
        placed.mapSubLevel(7,UUID1,sub,NEW);
        place = new BlueprintBlockPlaceContext(placed,sub,7,UUID1,BlockPos.ZERO,NEW,state);
        var body = new SubLevelData(7,UUID1,new Pose3d(),new BoundingBox3i(0,0,0,4,0,0),BlockPos.ZERO,
                List.of(state, Blocks.END_PORTAL.defaultBlockState()),List.of(new BlockData(BlockPos.ZERO,0,-1),
                new BlockData(LOCAL,0,-1),new BlockData(LOCAL.east(),1,-1)),List.of(),List.of(),new CompoundTag(),"target");
        gauges = new GaugeLinks(List.of(body),Rules.SKIP_NO_ITEM);
    }

    static FactoryPanelBlockEntity panel() {
        var panel = OBJ.newInstance(FactoryPanelBlockEntity.class);
        panel.panels = new EnumMap<>(PanelSlot.class);
        for (var slot : PanelSlot.values()) panel.panels.put(slot,new FactoryPanelBehaviour(panel,slot));
        return panel;
    }

    @Test void exactTypesAndMapperOnly() {
        for (var id : List.of(FACTORY,DISPLAY,"create:redstone_link","extra_gauges:linked_control","extra_gauges:integer_selector",
                "extra_gauges:redstone_port","extra_gauges:rose_quartz_port","extra_gauges:display_collector","extra_gauges:linked_lever"))
            assertTrue(GaugeLinks.handles(mapper,id));
        for (var id : List.of("create:packager","create:stock_ticker","create:item_vault","extra_gauges:linked_analog_lever","other:factory_panel"))
            assertFalse(GaugeLinks.handles(mapper,id));
        assertFalse(GaugeLinks.handles(null,FACTORY));
        assertFalse(GaugeLinks.handles(new SableBlueprintBlockMapper(){},FACTORY));
    }

    @Test void displayUsesActualSableCaptureAndPlacement() {
        var input = new CompoundTag(); input.put("TargetOffset", NbtUtils.writeBlockPos(LOCAL));
        input.putString("TargetDimension","minecraft:overworld");
        var components = new CompoundTag(); var click = new CompoundTag();
        click.put("selected_pos",NbtUtils.writeBlockPos(OLD.offset(LOCAL)));
        click.putString("selected_dim","minecraft:overworld");
        components.put("create:click_to_link_data",click); input.put("components",components);
        var raw = mapper.save(save,input); assertTrue(raw.contains(GaugeLinks.REF));
        var original = raw.copy(); var safe = new CompoundTag(); safe.putInt("TargetLine",3);
        gauges.project(DISPLAY,raw,safe,null,registries);
        assertEquals(original,raw); assertFalse(safe.contains("TargetOffset"));
        mapper.beforeLoadBlockEntity(place,safe);
        assertEquals(LOCAL,NbtUtils.readBlockPos(safe,"TargetOffset").orElseThrow());
        assertEquals(3,safe.getInt("TargetLine")); assertEquals("minecraft:the_nether",safe.getString("TargetDimension"));
        var restored = safe.getCompound("components").getCompound("create:click_to_link_data");
        assertEquals(NEW.offset(LOCAL),NbtUtils.readBlockPos(restored,"selected_pos").orElseThrow());
        assertEquals("minecraft:the_nether",restored.getString("selected_dim"));
    }

    @Test void staleMissingSkippedAndOutOfBoundsDoNotRetainOldCoordinates() {
        for (int x : List.of(-1,1,3,4,4000)) {
            var tag = new CompoundTag(); tag.put("TargetOffset",NbtUtils.writeBlockPos(new BlockPos(9,0,0)));
            if (x != -1) tag.put(GaugeLinks.REF,BlueprintRefTags.write(new BlueprintBlockRef(7,new BlockPos(x,0,0))));
            var safe = tag.copy(); safe.remove(GaugeLinks.REF);
            gauges.project(DISPLAY,tag,safe,null,registries);
            mapper.beforeLoadBlockEntity(place,safe);
            assertFalse(safe.contains(GaugeLinks.REF)); assertFalse(safe.contains("TargetOffset"));
        }
    }

    @Test void crossBodyLinksFollowPlacementOriginEvenForReorderedInput() {
        var sub = OBJ.newInstance(ServerSubLevel.class);
        var id = new UUID(0, 9);
        var oldOrigin = new BlockPos(200, 32, -50);
        var newOrigin = new BlockPos(-88, 70, 12);
        var sourceFrame = new SubLevelSaveFrame(7, UUID1, sub, new BoundingBox3i(80,60,50,84,60,50), OLD, new Pose3d());
        var otherFrame = new SubLevelSaveFrame(9, id, sub, new BoundingBox3i(200,32,-50,204,32,-50), oldOrigin, new Pose3d());
        var before = new BlueprintSaveSession(level,new Vector3d(),new BoundingBox3d());
        before.addFrame(sourceFrame); before.addFrame(otherFrame);
        var state = Blocks.STONE.defaultBlockState();
        var context = new BlueprintBlockSaveContext(before,sourceFrame,OLD,BlockPos.ZERO,state,null);
        var after = new BlueprintPlaceSession(level,new Vector3d(),new CompoundTag());
        after.mapSubLevel(7,UUID1,sub,NEW); after.mapSubLevel(9,id,sub,newOrigin);
        var destination = new BlueprintBlockPlaceContext(after,sub,7,UUID1,BlockPos.ZERO,NEW,state);
        var target = oldOrigin.offset(LOCAL);
        var tag = new CompoundTag(); tag.put("TargetOffset",NbtUtils.writeBlockPos(target.subtract(OLD)));
        var entries = new ListTag();
        entries.add(CatnipCodecUtils.encode(FactoryPanelPosition.CODEC,
                new FactoryPanelPosition(target,PanelSlot.TOP_RIGHT)).orElseThrow());
        tag.put("LinkedGauges",entries);
        var raw = mapper.save(context, tag);
        assertEquals(new BlueprintBlockRef(9,LOCAL),BlueprintRefTags.read(raw,GaugeLinks.REF).orElseThrow());
        var other = new SubLevelData(9,id,new Pose3d(),new BoundingBox3i(0,0,0,4,0,0),BlockPos.ZERO,
                List.of(state), List.of(new BlockData(LOCAL,0,-1),new BlockData(BlockPos.ZERO,0,-1),
                new BlockData(LOCAL.west(),0,-1)),List.of(),List.of(),new CompoundTag(),"other");
        var clean = new CompoundTag();
        new GaugeLinks(List.of(other),0).project(DISPLAY,raw,clean,null,registries);
        assertEquals(LOCAL, other.blocks().getFirst().localPos());
        mapper.beforeLoadBlockEntity(destination,clean);
        assertEquals(newOrigin.offset(LOCAL).subtract(NEW),NbtUtils.readBlockPos(clean,"TargetOffset").orElseThrow());
        var restored = clean.getList("LinkedGauges",Tag.TAG_COMPOUND).getCompound(0);
        assertEquals(new FactoryPanelPosition(newOrigin.offset(LOCAL),PanelSlot.TOP_RIGHT),
                CatnipCodecUtils.decode(FactoryPanelPosition.CODEC,restored).orElseThrow());
    }

    @Test void legacyAndMalformedReferencesCannotReintroduceSourceCoordinates() {
        var raw = new CompoundTag();
        var oldTarget = new FactoryPanelPosition(OLD.offset(LOCAL),PanelSlot.TOP_LEFT);
        var entries = new ListTag();
        var legacy = (CompoundTag)CatnipCodecUtils.encode(FactoryPanelPosition.CODEC,oldTarget).orElseThrow();
        entries.add(legacy);
        var invalid = legacy.copy();
        var ref = BlueprintRefTags.write(new BlueprintBlockRef(7,LOCAL)); ref.putString("extra","not canonical");
        invalid.put(GaugeLinks.REF,ref); entries.add(invalid);
        var noBody = legacy.copy(); noBody.put(GaugeLinks.REF,BlueprintRefTags.write(new BlueprintBlockRef(999,LOCAL)));
        entries.add(noBody); raw.put("LinkedGauges",entries);
        var safe = raw.copy(); safe.putString("Transmitter","safe");
        gauges.project("create:redstone_link",raw,safe,null,registries);
        assertFalse(safe.contains("LinkedGauges")); assertEquals("safe",safe.getString("Transmitter"));
        assertEquals(3,raw.getList("LinkedGauges",Tag.TAG_COMPOUND).size());
    }

    @Test void missingNetworkDoesNotFreezeRandomFrequencyOrActivateAnAbsentSlot() {
        var panel = panel();
        var input = new CompoundTag(); var data = new CompoundTag();
        data.putInt("FilterAmount", 12); input.put("top_left", data);
        var behaviour = panel.panels.get(PanelSlot.TOP_LEFT);
        behaviour.read(input, registries, false);
        var safe = new CompoundTag(); behaviour.writeSafe(safe, registries);
        assertTrue(safe.getCompound("top_left").hasUUID("Freq"));
        safe.put("top_right", data.copy());
        gauges.project(FACTORY, input, safe, panel, registries);
        assertFalse(safe.getCompound("top_left").contains("Freq"));
        assertEquals(12, safe.getCompound("top_left").getInt("FilterAmount"));
        assertFalse(safe.contains("top_right"));
    }

    @Test void realPanelWriterKeepsOnlyValidatedConnectionsAndRecipe() {
        var panel = panel(); var behaviour = panel.panels.get(PanelSlot.TOP_LEFT);
        var target = new FactoryPanelPosition(OLD.offset(LOCAL),PanelSlot.BOTTOM_RIGHT);
        var connection = new FactoryPanelConnection(target,3,2);
        var in = new CompoundTag(); in.putUUID("Freq",UUID1); in.putInt("RecipeOutput",4);
        in.putInt("PromiseClearingInterval",37); in.putString("RecipeAddress","dock");
        in.putString("Unknown","drop");
        var ingredients = new ItemStack(Items.IRON_INGOT);
        ingredients.set(DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(in.copy()));
        in.put("Craft",NBTHelper.writeItemList(List.of(ingredients,ItemStack.EMPTY),registries));
        var connections = new ListTag(); connections.add(CatnipCodecUtils.encode(FactoryPanelConnection.CODEC,connection).orElseThrow());
        in.put("TargetedBy",connections); in.put("TargetedByLinks",connections.copy()); in.put("TargetedByExtra",connections.copy());
        in.put("PairPos",NbtUtils.writeBlockPos(OLD.offset(LOCAL))); in.putInt("PairSlot",3);
        var outputs = new ListTag(); outputs.add(CatnipCodecUtils.encode(FactoryPanelPosition.CODEC,target).orElseThrow());
        in.put("Targeting",outputs);
        var raw = new CompoundTag(); raw.put("top_left",in); raw.putBoolean("Restocker",true);
        raw = mapper.save(save,raw);
        var safe = new CompoundTag(); panel.restocker = true;
        behaviour.read(raw,registries,false); behaviour.writeSafe(safe,registries);
        assertTrue(behaviour.isActive()); assertFalse(safe.getCompound("top_left").contains("TargetedBy"));
        var bad = connections.getCompound(0).copy(); bad.remove("amount"); connections.add(bad);
        var missing = outputs.getCompound(0).copy(); missing.putString("slot","bogus"); outputs.add(missing);
        var original = raw.copy(); gauges.project(FACTORY,raw,safe,panel,registries);
        assertEquals(original,raw); assertTrue(safe.getBoolean("Restocker"));
        mapper.beforeLoadBlockEntity(place,safe);
        var restored = safe.getCompound("top_left");
        assertFalse(restored.contains("Unknown")); assertEquals(3,restored.getInt("PairSlot"));
        assertEquals(UUID1, restored.getUUID("Freq"));
        assertEquals(NEW.offset(LOCAL),NbtUtils.readBlockPos(restored,"PairPos").orElseThrow());
        assertEquals(1,restored.getList("TargetedByExtra",Tag.TAG_COMPOUND).size());
        var after = panel().panels.get(PanelSlot.TOP_LEFT); after.read(safe,registries,false);
        var dest = new FactoryPanelPosition(NEW.offset(LOCAL),PanelSlot.BOTTOM_RIGHT);
        assertEquals(Set.of(dest),after.targeting); assertEquals(3,after.targetedBy.get(dest).amount);
        assertEquals(2,after.targetedByLinks.get(dest.pos()).arrowBendMode);
        assertEquals("dock",after.recipeAddress); assertEquals(4,after.recipeOutput);
        assertEquals(37,after.promiseClearingInterval); assertEquals(2,after.activeCraftingArrangement.size());
        assertTrue(after.activeCraftingArrangement.getFirst().is(Items.IRON_INGOT));
        assertFalse(after.activeCraftingArrangement.getFirst().has(DataComponents.CUSTOM_DATA));
    }
}
