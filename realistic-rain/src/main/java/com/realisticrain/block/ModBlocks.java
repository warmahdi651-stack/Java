package com.realisticrain.block;

import com.realisticrain.RealisticRainMod;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, RealisticRainMod.MOD_ID);

    public static final RegistryObject<RainPuddleBlock> RAIN_PUDDLE = BLOCKS.register(
        "rain_puddle",
        () -> new RainPuddleBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WATER)
            .replaceable()
            .noCollission()
            .noOcclusion()
            .noLootTable()
            .randomTicks()
            .strength(0.0F)
            .pushReaction(PushReaction.DESTROY)
            .sound(SoundType.EMPTY))
    );

    public static final RegistryObject<RainFloodBlock> FLOOD_WATER = BLOCKS.register(
        "flood_water",
        () -> new RainFloodBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WATER)
            .replaceable()
            .noCollission()
            .noOcclusion()
            .noLootTable()
            .randomTicks()
            .strength(0.0F)
            .pushReaction(PushReaction.DESTROY)
            .sound(SoundType.EMPTY))
    );

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
    }

    private ModBlocks() {}
}
