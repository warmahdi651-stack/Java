package com.realisticrain.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * Ultra-soft, billowing ground mist driven by wind during rain, or gently rising
 * warm evaporation steam after the shower clears.
 */
public class RainMistParticle extends TextureSheetParticle {
    private final float peakAlpha;
    private final float startSize;
    private final float endSize;

    protected RainMistParticle(ClientLevel level, double x, double y, double z,
                               double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z, vx, vy, vz);
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.lifetime = 55 + this.random.nextInt(45);
        this.startSize = 0.85F + this.random.nextFloat() * 0.55F;
        this.endSize = this.startSize * (1.75F + this.random.nextFloat() * 0.45F);
        this.quadSize = this.startSize;
        this.peakAlpha = 0.11F + this.random.nextFloat() * 0.07F;
        this.alpha = 0.0F;
        this.roll = this.random.nextFloat() * Mth.TWO_PI;
        this.oRoll = this.roll;
        this.setColor(0.86F, 0.91F, 0.96F);
        this.pickSprite(sprites);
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
        this.move(this.xd, this.yd, this.zd);
        this.xd *= 0.992;
        this.zd *= 0.992;
        this.roll += 0.004F;

        float t = (float) this.age / (float) this.lifetime;
        // Smooth bell envelope: gentle fade in, slow evaporate out
        float env = Mth.sin(t * Mth.PI);
        this.alpha = this.peakAlpha * env * env;
        this.quadSize = Mth.lerp(t, this.startSize, this.endSize);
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
            return new RainMistParticle(level, x, y, z, vx, vy, vz, this.sprites);
        }
    }
}
