package com.realisticrain.client.particle;

import com.realisticrain.block.ModBlocks;
import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.client.ClientWeatherState;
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
 * Water droplet that briefly clings and swells beneath a wet roof eave or leaf canopy,
 * then detaches under gravity and lands with a tiny splash or concentric puddle ripple.
 */
public class RoofDripParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final int hangTicks;
    private boolean falling = false;

    protected RoofDripParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        this.xd = 0.0;
        this.yd = 0.0;
        this.zd = 0.0;
        this.gravity = 0.0F;
        this.hasPhysics = true;
        this.hangTicks = 12 + this.random.nextInt(18);
        this.lifetime = this.hangTicks + 65;
        this.quadSize = 0.042F;
        this.setSize(0.02F, 0.02F);
        this.setColor(0.76F, 0.90F, 1.0F);
        this.alpha = 0.85F;
        this.setSprite(sprites.get(0, 2));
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

        if (!this.falling) {
            BlockPos roofPos = BlockPos.containing(this.x, this.y + 0.15, this.z);
            boolean roofGone = this.level.getBlockState(roofPos).isAir();
            float grow = (float) this.age / (float) this.hangTicks;
            this.quadSize = 0.036F + 0.032F * grow;
            this.setSprite(this.sprites.get(grow > 0.55F ? 1 : 0, 2));
            if (roofGone || this.age >= this.hangTicks) {
                this.falling = true;
                this.gravity = 0.065F;
                this.setSprite(this.sprites.get(2, 2));
                this.xd = ClientWeatherState.getWindX(1.0F) * 0.035;
                this.zd = ClientWeatherState.getWindZ(1.0F) * 0.035;
            }
            return;
        }

        this.yd -= this.gravity;
        this.move(this.xd, this.yd, this.zd);
        this.xd *= 0.96;
        this.zd *= 0.96;

        BlockPos pos = BlockPos.containing(this.x, this.y + 0.01, this.z);
        BlockState state = this.level.getBlockState(pos);
        FluidState fluid = state.getFluidState();
        if (fluid.is(FluidTags.LAVA)) {
            this.level.addParticle(ParticleTypes.SMOKE, this.x, pos.getY() + fluid.getHeight(this.level, pos) + 0.05, this.z, 0, 0.035, 0);
            this.remove();
            return;
        }
        boolean hitWater = fluid.is(FluidTags.WATER);
        boolean hitPuddle = state.is(ModBlocks.RAIN_PUDDLE.get());

        if (this.onGround || hitWater || hitPuddle) {
            double impactY = hitPuddle ? pos.getY() + RainPuddleBlock.surfaceHeight(state) + 0.015
                : (hitWater ? pos.getY() + fluid.getHeight(this.level, pos) + 0.015 : this.y + 0.02);

            if (hitWater || hitPuddle) {
                this.level.addParticle(ModParticles.WATER_RIPPLE.get(), this.x, impactY, this.z, 0, 0, 0);
                if (RainClientConfig.ENABLE_DRIP_SOUNDS.get() && this.random.nextInt(5) == 0) {
                    float vol = 0.14F * RainClientConfig.AUDIO_VOLUME_MULTIPLIER.get().floatValue();
                    if (vol > 0.01F) {
                        this.level.playLocalSound(this.x, impactY, this.z,
                            ModSounds.WATER_DRIP.get(), SoundSource.WEATHER, vol, 0.88F + this.random.nextFloat() * 0.28F, false);
                    }
                }
            } else {
                this.level.addParticle(ModParticles.RAIN_SPLASH.get(), this.x, impactY, this.z, 0, 0.01, 0);
            }
            this.remove();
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
            return new RoofDripParticle(level, x, y, z, this.sprites);
        }
    }
}
