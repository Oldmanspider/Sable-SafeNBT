package dev.sablesafe;

import com.simibubi.create.content.logistics.factoryBoard.*;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBlock.PanelSlot;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import dev.rew1nd.sableschematicapi.api.blueprint.*;
import dev.rew1nd.sableschematicapi.api.blueprint.survival.*;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint.*;
import dev.rew1nd.sableschematicapi.compat.BlueprintRefTags;
import dev.rew1nd.sableschematicapi.survival.BlueprintBlockCostRules;
import dev.rew1nd.sableschematicapi.survival.filmprinter.BlueprintMaterialQuoteCompiler;
import dev.ryanhcode.sable.companion.math.*;
import net.createmod.catnip.codecs.CatnipCodecUtils;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.*;
import org.joml.Vector3d;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Disposable probe JVM only. Use real Create panel serialization; substitute the unregistered gauge item. */
public final class GaugeFixture {
    private static BlockEntityType<Panel> type;
    private static class Gauge extends FactoryPanelBlock {
        Gauge() { super(BlockBehaviour.Properties.of()); }
        @Override public Item asItem() { return Items.CLOCK; }
        @Override public BlockEntityType<Panel> getBlockEntityType() { return type; }
    }
    private static class Panel extends FactoryPanelBlockEntity {
        Panel(BlockPos pos, BlockState state) { super(type,pos,state); }
        @Override public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
            panels = new EnumMap<>(PanelSlot.class);
            for (var slot : PanelSlot.values()) {
                var behaviour = new FactoryPanelBehaviour(this,slot) {
                    @Override public ItemRequirement getRequiredItems() {
                        return isActive() ? new ItemRequirement(ItemRequirement.ItemUseType.CONSUME, Items.CLOCK) : ItemRequirement.NONE;
                    }
                };
                panels.put(slot,behaviour); behaviours.add(behaviour);
            }
        }
    }

    public static void exercise(ServerLevel level) throws Exception {
        var blocks = (MappedRegistry<Block>)BuiltInRegistries.BLOCK;
        var types = (MappedRegistry<BlockEntityType<?>>)BuiltInRegistries.BLOCK_ENTITY_TYPE;
        blocks.unfreeze(); types.unfreeze();
        var gauge = Registry.register(blocks,ResourceLocation.parse("create:factory_gauge"),new Gauge());
        var spring = Registry.register(blocks,ResourceLocation.parse("simulated:spring"),new ObserverBlock(BlockBehaviour.Properties.of()));
        type = Registry.register(types,ResourceLocation.parse("create:factory_panel"),
                new BlockEntityType<>(Panel::new, Set.of(gauge), null));
        blocks.freeze(); types.freeze();
        springChecks(spring);
        var compat = "dev.rew1nd.sableschematicapi.compat.create.";
        var mapper = Class.forName(compat+"CreateLinkMapper").getDeclaredConstructor();
        mapper.setAccessible(true);
        SableBlueprintMapperRegistry.register(type,(SableBlueprintBlockMapper)mapper.newInstance());
        var rule = Class.forName(compat+"CreateSchematicRequirementCostRule").getDeclaredConstructor();
        rule.setAccessible(true); BlueprintBlockCostRules.registerFallback((BlueprintBlockCostRule)rule.newInstance());
        SafeTags.install();
        var old = new HashMap<TagKey<Block>,List<Holder<Block>>>();
        blocks.getTags().forEach(pair -> old.put(pair.getFirst(), pair.getSecond().stream().toList()));
        var nbt = new CompoundTag(); nbt.putString("id","create:factory_panel"); nbt.putString("Inventory","not a setting");
        var position = (CompoundTag)CatnipCodecUtils.encode(FactoryPanelPosition.CODEC,
                new FactoryPanelPosition(new BlockPos(900,30,17),PanelSlot.BOTTOM_RIGHT)).orElseThrow();
        position.put(GaugeLinks.REF,BlueprintRefTags.write(new BlueprintBlockRef(8,BlockPos.ZERO)));
        var outputs = new ListTag(); outputs.add(position);
        try {
            int count = 0;
            for (var slot : PanelSlot.values()) {
                var data = new CompoundTag(); data.putUUID("Freq",new UUID(0,5)); data.put("Targeting",outputs.copy());
                data.putInt("RecipeOutput", 3); data.putString("unapproved","skip");
                nbt.put(slot.getSerializedName(),data); count++;
                var original = blueprint(gauge,nbt);
                var ready = Guard.prepare(level,original);
                var tag = ready.subLevels().getFirst().blockEntities().getFirst();
                assertFalse(tag.contains("Inventory"));
                var output = tag.getCompound(slot.getSerializedName());
                assertFalse(output.contains("unapproved")); assertEquals(3,output.getInt("RecipeOutput"));
                var target = output.getList("Targeting",Tag.TAG_COMPOUND).getCompound(0);
                assertTrue(target.contains(GaugeLinks.REF));
                assertEquals(BlockPos.ZERO,NbtUtils.readBlockPos(target,"pos").orElseThrow());
                assertEquals(nbt,original.subLevels().getFirst().blockEntities().getFirst());
                var compiler = new BlueprintMaterialQuoteCompiler(level,BlockPos.ZERO,ready);
                for (int i=0;i<12 && !compiler.isDone();i++) compiler.step(4);
                assertTrue(compiler.isDone()); var quote = compiler.result();
                assertTrue(quote.admitted(), () -> quote.issue().toString());
                assertEquals(count,quote.requiredCount(new ItemStack(Items.CLOCK)));
            }
            var policy = new HashMap<>(old);
            policy.put(BlueprintNbtPolicyTags.FULL_NBT_LOAD,List.of(gauge.builtInRegistryHolder())); blocks.bindTags(policy);
            var full = Guard.prepare(level,blueprint(gauge,nbt)).subLevels().getFirst().blockEntities().getFirst();
            assertFalse(full.contains("Inventory"));
            assertFalse(full.getCompound("top_left").contains("unapproved"));
            assertEquals(3,full.getCompound("top_left").getInt("RecipeOutput"));
            policy.put(BlueprintNbtPolicyTags.NO_NBT_LOAD,List.of(gauge.builtInRegistryHolder())); blocks.bindTags(policy);
            assertTrue(Guard.prepare(level,blueprint(gauge,nbt)).subLevels().getFirst().blockEntities().isEmpty());
            policy.put(BlueprintNbtPolicyTags.BUILD_DENIED,List.of(gauge.builtInRegistryHolder())); blocks.bindTags(policy);
            assertEquals(Rejection.DENIED.text,Guard.check(level,blueprint(gauge,nbt)));
        } finally { blocks.bindTags(old); }
    }

    // FACING comes from ObserverBlock. The callback models Simulated's getBoolean/putBoolean normalization.
    private static void springChecks(Block spring) {
        var controller = new CompoundTag(); controller.putBoolean("Controller",true);
        controller.putDouble("DesiredLength",2);
        controller.put(MechanicalParts.GOAL,BlueprintRefTags.write(new BlueprintBlockRef(8,BlockPos.ZERO.east())));
        var follower = controller.copy(); follower.putBoolean("Controller",false);
        follower.put(MechanicalParts.GOAL,BlueprintRefTags.write(new BlueprintBlockRef(8,BlockPos.ZERO)));
        for (Tag role : Arrays.asList(null,IntTag.valueOf(0),ByteTag.valueOf((byte)2),ByteTag.valueOf((byte)0))) {
            var first = controller.copy(); var second = follower.copy();
            if (role == null) second.remove("Controller");
            else if (role instanceof ByteTag b && b.getAsByte() == 2) first.put("Controller",role);
            else second.put("Controller",role);
            var body = new SubLevelData(8,new UUID(0,8),new Pose3d(),new BoundingBox3i(0,0,0,1,0,0),BlockPos.ZERO,
                    List.of(spring.defaultBlockState()),List.of(new BlockData(BlockPos.ZERO,0,0),new BlockData(BlockPos.ZERO.east(),0,1)),
                    List.of(first,second),List.of(),new CompoundTag(),"spring");
            var reads = new ArrayList<Integer>();
            Runnable project = () -> new BlockFilter(0).apply(List.of(body),new CompoundTag(),new EntityFilter(0,t -> fail()),
                    (part,block) -> {
                        reads.add(block.blockEntityDataId());
                        var tag = part.blockEntities().get(block.blockEntityDataId()).copy();
                        tag.putBoolean("Controller",tag.getBoolean("Controller"));
                        return tag;
                    }, tag -> fail());
            if (ByteTag.valueOf((byte)0).equals(role)) {
                project.run(); assertEquals(List.of(0,1),reads);
            } else {
                assertEquals(Rejection.PART,assertThrows(Rejection.Failure.class,project::run).reason);
                assertEquals(ByteTag.valueOf((byte)2).equals(role) ? List.of() : List.of(0),reads);
            }
            assertEquals(List.of(first,second),body.blockEntities());
        }
    }

    private static SableBlueprint blueprint(Block block, CompoundTag tag) {
        var body = new SubLevelData(8,new UUID(0,8),new Pose3d(),new BoundingBox3i(0,0,0,0,0,0),BlockPos.ZERO,
                List.of(block.defaultBlockState()),List.of(new BlockData(BlockPos.ZERO,0,0)),List.of(tag),List.of(),new CompoundTag(),"gauge");
        return new SableBlueprint(new Vector3d(),new BoundingBox3d(0,0,0,1,1,1),List.of(body),new CompoundTag());
    }
}
