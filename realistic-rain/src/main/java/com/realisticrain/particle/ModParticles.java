package com.realisticrain.particle;

import com.realisticrain.RealisticRainMod;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
        DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, RealisticRainMod.MOD_ID);

    public static final RegistryObject<SimpleParticleType> RAIN_SPLASH =
        PARTICLES.register("rain_splash", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> WATER_RIPPLE =
        PARTICLES.register("water_ripple", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> ROOF_DRIP =
        PARTICLES.register("roof_drip", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> RAIN_MIST =
        PARTICLES.register("rain_mist", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> SPRAY_DROP =
        PARTICLES.register("spray_drop", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> WIND_LEAF =
        PARTICLES.register("wind_leaf", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> HAIL =
        PARTICLES.register("hail", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> FIREFLY =
        PARTICLES.register("firefly", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> EAVE_STREAM =
        PARTICLES.register("eave_stream", () -> new SimpleParticleType(false));

    public static void register(IEventBus bus) {
        PARTICLES.register(bus);
    }

    private ModParticles() {}
}
