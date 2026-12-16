package com.realisticwind.item;

import com.realisticwind.RealisticWindMod;
import com.realisticwind.block.ModBlocks;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, RealisticWindMod.MOD_ID);

    public static final RegistryObject<Item> WIND_CHIME = ITEMS.register(
        "wind_chime",
        () -> new BlockItem(ModBlocks.WIND_CHIME.get(), new Item.Properties())
    );

    private ModItems() {}
}
