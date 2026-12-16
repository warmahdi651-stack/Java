package com.realisticrain.sound;

import com.realisticrain.RealisticRainMod;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
        DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, RealisticRainMod.MOD_ID);

    public static final RegistryObject<SoundEvent> RAIN_DRIZZLE = reg("rain_drizzle");
    public static final RegistryObject<SoundEvent> RAIN_STEADY = reg("rain_steady");
    public static final RegistryObject<SoundEvent> RAIN_HEAVY = reg("rain_heavy");
    public static final RegistryObject<SoundEvent> RAIN_WIND = reg("rain_wind");
    public static final RegistryObject<SoundEvent> RAIN_MUFFLED = reg("rain_muffled");
    public static final RegistryObject<SoundEvent> LEAF_RUSTLE = reg("leaf_rustle");

    public static final RegistryObject<SoundEvent> RAIN_ROOF_WOOD = reg("rain_roof_wood");
    public static final RegistryObject<SoundEvent> RAIN_ROOF_METAL = reg("rain_roof_metal");
    public static final RegistryObject<SoundEvent> RAIN_ROOF_GLASS = reg("rain_roof_glass");
    public static final RegistryObject<SoundEvent> RAIN_ROOF_LEAVES = reg("rain_roof_leaves");
    public static final RegistryObject<SoundEvent> RAIN_ROOF_STONE = reg("rain_roof_stone");
    public static final RegistryObject<SoundEvent> RAIN_ROOF_WOOL = reg("rain_roof_wool");

    public static final RegistryObject<SoundEvent> PUDDLE_STEP = reg("puddle_step");
    public static final RegistryObject<SoundEvent> PUDDLE_SPLASH = reg("puddle_splash");
    public static final RegistryObject<SoundEvent> WATER_DRIP = reg("water_drip");
    public static final RegistryObject<SoundEvent> HAIL_TAP = reg("hail_tap");
    public static final RegistryObject<SoundEvent> THUNDER_DISTANT = reg("thunder_distant");
    public static final RegistryObject<SoundEvent> THUNDER_CRACK = reg("thunder_crack");
    public static final RegistryObject<SoundEvent> SIZZLE_RAIN = reg("sizzle_rain");
    public static final RegistryObject<SoundEvent> FLOOD_RUSH = reg("flood_rush");

    private static RegistryObject<SoundEvent> reg(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(RealisticRainMod.id(name)));
    }

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }

    private ModSounds() {}
}
