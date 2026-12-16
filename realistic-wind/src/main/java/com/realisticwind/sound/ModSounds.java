package com.realisticwind.sound;

import com.realisticwind.RealisticWindMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
        DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, RealisticWindMod.MOD_ID);

    public static final RegistryObject<SoundEvent> WIND_CALM = reg("wind_calm");
    public static final RegistryObject<SoundEvent> WIND_BREEZE = reg("wind_breeze");
    public static final RegistryObject<SoundEvent> WIND_STRONG = reg("wind_strong");
    public static final RegistryObject<SoundEvent> WIND_HOWL = reg("wind_howl");
    public static final RegistryObject<SoundEvent> WIND_WHISTLE = reg("wind_whistle");
    public static final RegistryObject<SoundEvent> WIND_MUFFLED = reg("wind_muffled");
    public static final RegistryObject<SoundEvent> WIND_ALPINE = reg("wind_alpine");
    public static final RegistryObject<SoundEvent> WIND_LEAVES = reg("wind_leaves");
    public static final RegistryObject<SoundEvent> WIND_PINE = reg("wind_pine");
    public static final RegistryObject<SoundEvent> WIND_GRASS = reg("wind_grass");
    public static final RegistryObject<SoundEvent> WIND_SAND = reg("wind_sand");
    public static final RegistryObject<SoundEvent> WIND_SNOW = reg("wind_snow");
    public static final RegistryObject<SoundEvent> WIND_CREAK = reg("wind_creak");
    public static final RegistryObject<SoundEvent> WIND_GUST = reg("wind_gust");
    public static final RegistryObject<SoundEvent> WIND_CHIME = reg("wind_chime");

    private static RegistryObject<SoundEvent> reg(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(
            new ResourceLocation(RealisticWindMod.MOD_ID, name)));
    }

    private ModSounds() {}
}
