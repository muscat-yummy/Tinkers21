package slimeknights.tconstruct.port;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.testframework.gametest.ExtendedGameTestHelper;
import slimeknights.mantle.block.entity.INameableMenuProvider;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.fluids.TinkerFluids;
import slimeknights.tconstruct.library.fluid.FluidItemData;
import slimeknights.tconstruct.smeltery.block.entity.ITankBlockEntity;

/** Real survival mining, native loot evaluation, item serialization and BlockItem placement. */
@GameTestHolder("tconstruct")
@PrefixGameTestTemplate(false)
public final class TankDropsGameTest {
  private static final String[] BLOCKS={
    "seared_fuel_tank","seared_fuel_gauge","seared_ingot_tank","seared_ingot_gauge",
    "scorched_fuel_tank","scorched_fuel_gauge","scorched_ingot_tank","scorched_ingot_gauge",
    "seared_fluid_cannon","scorched_fluid_cannon","end_fluid_cannon",
    "seared_lantern","scorched_lantern","seared_casting_tank"
  };

  @GameTest(template="smeltery",timeoutTicks=150)
  public static void survivalTankBreakDropSerializeAndReplace(GameTestHelper helper) {
    var level=helper.getLevel();
    var player=new ExtendedGameTestHelper(helper.testInfo).makeTickingMockServerPlayerInLevel(GameType.SURVIVAL);
    BlockPos relative=new BlockPos(2,1,2), pos=helper.absolutePos(relative);
    player.setPos(pos.getX()+0.5,pos.getY()+1,pos.getZ()+2.5);
    helper.setBlock(relative.below(),Blocks.STONE);
    Component name=Component.literal("Issue 3 tank");
    for(String path:BLOCKS) {
      var block=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("tconstruct",path));
      helper.setBlock(relative,block);
      var original=level.getBlockEntity(pos);
      helper.assertTrue(original instanceof ITankBlockEntity,"Not a tank: "+path);
      var tank=((ITankBlockEntity)original).getTank();
      FluidStack expected=new FluidStack(TinkerFluids.moltenManyullyn.get(),Math.min(333,tank.getCapacity()));
      var metadata=new CompoundTag(); metadata.putString("issue","tank-break-3");
      expected.set(DataComponents.CUSTOM_DATA,CustomData.of(metadata));
      tank.setFluid(expected.copy());
      if(original instanceof INameableMenuProvider named) named.setCustomName(name);
      for(int cycle=0;cycle<2;cycle++) {
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND_PICKAXE));
        helper.assertTrue(player.gameMode.destroyBlock(pos) && level.getBlockState(pos).isAir(),"Survival mining failed: "+path);
        var drops=level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(1));
        var matching=drops.stream().filter(e->e.getItem().is(block.asItem())).toList();
        helper.assertTrue(matching.size()==1 && matching.get(0).getItem().getCount()==1,"Drop missing/duplicated: "+path);
        ItemStack drop=matching.get(0).getItem().copy(); matching.get(0).discard();
        helper.assertTrue(drop.has(FluidItemData.CONTENTS.get()) &&
          FluidStack.matches(FluidItemData.getTank(drop,"tank"),expected),"Dropped liquid lost type/amount/components: "+path);
        helper.assertTrue(!drop.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().contains("tank"),
          "Drop still uses legacy custom_data.tank: "+path);
        if(original instanceof INameableMenuProvider) helper.assertTrue(name.equals(drop.get(DataComponents.CUSTOM_NAME)),"Tank name lost: "+path);
        drop=ItemStack.parseOptional(level.registryAccess(),(CompoundTag)drop.save(level.registryAccess()));
        helper.assertTrue(FluidStack.matches(FluidItemData.getTank(drop,"tank"),expected),"Item save/load lost fluid: "+path);
        player.setItemInHand(InteractionHand.MAIN_HAND,drop);
        var hit=new BlockHitResult(Vec3.atCenterOf(pos.below()).add(0,0.5,0),Direction.UP,pos.below(),false);
        helper.assertTrue(((BlockItem)drop.getItem()).place(new BlockPlaceContext(player,InteractionHand.MAIN_HAND,drop,hit)).consumesAction(),
          "Native BlockItem placement failed: "+path);
        helper.assertTrue(drop.isEmpty(),"Survival placement did not consume exactly one tank: "+path);
        var restored=level.getBlockEntity(pos);
        helper.assertTrue(restored instanceof ITankBlockEntity && FluidStack.matches(((ITankBlockEntity)restored).getTank().getFluid(),expected),
          "Replaced tank lost fluid: "+path);
      }
      // Empty tanks must remain empty and must not gain a contents component.
      ((ITankBlockEntity)level.getBlockEntity(pos)).getTank().setFluid(FluidStack.EMPTY);
      player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND_PICKAXE));
      helper.assertTrue(player.gameMode.destroyBlock(pos),"Empty tank mining failed: "+path);
      var drops=level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(1));
      var matching=drops.stream().filter(e->e.getItem().is(block.asItem())).toList();
      helper.assertTrue(matching.size()==1 && !matching.get(0).getItem().has(FluidItemData.CONTENTS.get()),"Empty tank gained fluid: "+path);
      matching.get(0).discard();
    }
    TConstruct.LOG.info("TiC issue3 all14 tank variants survival break native drop components serialization twice replace and empty tanks PASS");
    helper.succeed();
  }
}
