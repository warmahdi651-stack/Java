package com.realisticrain.client.particle;

import com.realisticrain.client.ClientWeatherState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * Biome-tinted wet leaf torn from nearby trees during gusty rain/storms,
 * tumbling sideways on the wind with gentle flutter before resting briefly on damp ground.
 */
public class WindLeafParticle extends TextureSheetParticle {
    private final float spinSpeed;
    private final float flutterPhase;
    private int groundTicks = 0;

    protected WindLeafParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.pickSprite(sprites);
        this.hasPhysics = true;
        this.setSize(0.06F, 0.04F);
        this.quadSize = 0.11F + this.random.nextFloat() * 0.065F;
        this.lifetime = 85 + this.random.nextInt(70);
        this.gravity = 0.0045F + this.random.nextFloat() * 0.0025F;
        this.spinSpeed = (this.random.nextBoolean() ? 1.0F : -1.0F) * (0.08F + this.random.nextFloat() * 0.14F);
        this.flutterPhase = this.random.nextFloat() * Mth.TWO_PI;
        this.roll = this.random.nextFloat() * Mth.TWO_PI;
        this.oRoll = this.roll;

        // Tint with biome foliage color slightly darkened for wet-leaf richness
        int foliage = BiomeColors.getAverageFoliageColor(level, BlockPos.containing(x, y, z));
        float r = ((foliage >> 16) & 0xFF) / 255.0F * 0.78F;
        float g = ((foliage >> 8) & 0xFF) / 255.0F * 0.84F;
        float b = (foliage & 0xFF) / 255.0F * 0.76F;
        this.setColor(Mth.clamp(r, 0.18F, 0.92F), Mth.clamp(g, 0.25F, 0.92F), Mth.clamp(b, 0.16F, 0.88F));
        this.alpha = 0.92F;

        this.xd = ClientWeatherState.getWindX(1.0F) * 0.14;
        this.yd = -0.02;
        this.zd = ClientWeatherState.getWindZ(1.0F) * 0.14;
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        this.oRoll = this.roll;
        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }

        if (this.onGround) {
            // Wet leaves cling briefly to the ground and fade cleanly
            this.xd *= 0.45;
            this.zd *= 0.45;
            if (++this.groundTicks > 22) {
                this.alpha = Math.max(0.0F, this.alpha - 0.08F);
                if (this.alpha <= 0.02F) {
                    this.remove();
                }
            }
            return;
        }

        float wx = ClientWeatherState.getWindX(1.0F);
        float wz = ClientWeatherState.getWindZ(1.0F);
        float flutter = Mth.sin(this.age * 0.28F + this.flutterPhase);
        this.xd = Mth.lerp(0.08F, (float) this.xd, wx * 0.19F + flutter * 0.035F);
        this.zd = Mth.lerp(0.08F, (float) this.zd, wz * 0.19F - flutter * 0.035F);
        this.yd = Math.max(-0.11, this.yd - this.gravity + Mth.cos(this.age * 0.22F + this.flutterPhase) * 0.0045);
        this.roll += this.spinSpeed * (0.65F + 0.35F * Math.abs(flutter));

        this.move(this.xd, this.yd, this.zd);
        if (this.lifetime - this.age < 12) {
            this.alpha = (this.lifetime - this.age) / 12.0F * 0.92F;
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
            return new WindLeafParticle(level, x, y, z, this.sprites);
        }
    }
}
