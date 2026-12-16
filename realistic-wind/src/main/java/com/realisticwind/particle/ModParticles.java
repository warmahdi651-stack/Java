package com.realisticwind.particle;

import com.realisticwind.RealisticWindMod;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
        DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, RealisticWindMod.MOD_ID);

    public static final RegistryObject<SimpleParticleType> BLOWN_LEAF = reg("blown_leaf");
    public static final RegistryObject<SimpleParticleType> CHERRY_PETAL = reg("cherry_petal");
    public static final RegistryObject<SimpleParticleType> POLLEN_MOTE = reg("pollen_mote");
    public static final RegistryObject<SimpleParticleType> SAND_GRAIN = reg("sand_grain");
    public static final RegistryObject<SimpleParticleType> SNOW_DRIFT = reg("snow_drift");
    public static final RegistryObject<SimpleParticleType> SEA_SPRAY = reg("sea_spray");

    private static RegistryObject<SimpleParticleType> reg(String name) {
        return PARTICLES.register(name, () -> new SimpleParticleType(false));
    }

    private ModParticles() {}
}
