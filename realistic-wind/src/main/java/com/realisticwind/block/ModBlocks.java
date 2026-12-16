package com.realisticwind.block;

import com.realisticwind.RealisticWindMod;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, RealisticWindMod.MOD_ID);

    public static final RegistryObject<WindChimeBlock> WIND_CHIME = BLOCKS.register(
        "wind_chime",
        () -> new WindChimeBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD)
            .strength(0.6F)
            .noOcclusion()
            .sound(SoundType.LANTERN)
            .pushReaction(PushReaction.DESTROY))
    );

    private ModBlocks() {}
}
