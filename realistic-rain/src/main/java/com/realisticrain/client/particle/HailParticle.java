package com.realisticrain.client.particle;

import com.realisticrain.block.ModBlocks;
import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.config.RainClientConfig;
import com.realisticrain.particle.ModParticles;
import com.realisticrain.sound.ModSounds;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * Glossy icy hailstone that plunges fast with the storm wind and physically
 * bounces 1-2 times off solid ground/roofs with a crisp crystalline tap sound.
 */
public class HailParticle extends TextureSheetParticle {
    private int bounces = 0;

    protected HailParticle(ClientLevel level, double x, double y, double z,
                           double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z, vx, vy, vz);
        this.pickSprite(sprites);
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.gravity = 0.085F;
        this.hasPhysics = true;
        this.setSize(0.03F, 0.03F);
        this.quadSize = 0.048F + this.random.nextFloat() * 0.032F;
        this.lifetime = 48;
        this.setColor(0.90F, 0.96F, 1.0F);
        this.alpha = 0.95F;
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }

        double prevVy = this.yd;
        this.yd -= this.gravity;
        this.move(this.xd, this.yd, this.zd);

        BlockPos pos = BlockPos.containing(this.x, this.y, this.z);
        BlockState state = this.level.getBlockState(pos);
        FluidState fluid = state.getFluidState();

        if (fluid.is(FluidTags.LAVA)) {
            this.level.addParticle(ParticleTypes.SMOKE, this.x, this.y + 0.1, this.z, 0, 0.04, 0);
            this.remove();
            return;
        }
        if (fluid.is(FluidTags.WATER) || state.is(ModBlocks.RAIN_PUDDLE.get())) {
            double sy = state.is(ModBlocks.RAIN_PUDDLE.get())
                ? pos.getY() + RainPuddleBlock.surfaceHeight(state) + 0.015
                : pos.getY() + fluid.getHeight(this.level, pos) + 0.015;
            this.level.addParticle(ModParticles.WATER_RIPPLE.get(), this.x, sy, this.z, 0, 0, 0);
            this.level.addParticle(ModParticles.RAIN_SPLASH.get(), this.x, sy, this.z, 0, 0.025, 0);
            this.remove();
            return;
        }

        if (this.onGround) {
            if (this.bounces == 0) {
                this.bounces++;
                this.yd = Math.min(0.24, Math.abs(prevVy) * (0.34 + this.random.nextDouble() * 0.16));
                this.xd = (this.random.nextDouble() - 0.5) * 0.14;
                this.zd = (this.random.nextDouble() - 0.5) * 0.14;
                this.onGround = false;
                this.level.addParticle(ModParticles.RAIN_SPLASH.get(), this.x, this.y + 0.02, this.z, 0, 0.015, 0);
                if (this.random.nextInt(14) == 0) {
                    float vol = 0.16F * RainClientConfig.AUDIO_VOLUME_MULTIPLIER.get().floatValue();
                    if (vol > 0.01F) {
                        this.level.playLocalSound(this.x, this.y, this.z,
                            ModSounds.HAIL_TAP.get(), SoundSource.WEATHER, vol, 0.85F + this.random.nextFloat() * 0.35F, false);
                    }
                }
            } else {
                this.remove();
            }
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double vx, double vy, double vz) {
            return new HailParticle(level, x, y, z, vx, vy, vz, this.sprites);
        }
    }
}
