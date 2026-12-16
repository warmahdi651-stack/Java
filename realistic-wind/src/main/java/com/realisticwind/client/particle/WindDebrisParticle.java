package com.realisticwind.client.particle;

import com.realisticwind.client.ClientWindState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * Lightweight, physically expressive airborne wind particle used for:
 * leaves (tinted via xd/yd/zd? No — leaves take velocity normally and read biome foliage color at spawn),
 * cherry petals, glowing pollen motes, desert sand grains, horizontal snowdrifts, and sea spray.
 */
public class WindDebrisParticle extends TextureSheetParticle {
    private final float baseAlpha;
    private final float windFollow;
    private final float swirlAmp;
    private final float swirlFreq;
    private final float spinRate;
    private final float phase;

    protected WindDebrisParticle(ClientLevel level, double x, double y, double z,
                                 double vx, double vy, double vz,
                                 SpriteSet sprites, float size, int life, float gravity,
                                 float alpha, float windFollow, float swirlAmp, float swirlFreq, float spinRate) {
        super(level, x, y, z, vx, vy, vz);
        this.pickSprite(sprites);
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.quadSize = size;
        this.lifetime = life;
        this.gravity = gravity;
        this.baseAlpha = alpha;
        this.windFollow = windFollow;
        this.swirlAmp = swirlAmp;
        this.swirlFreq = swirlFreq;
        this.spinRate = spinRate;
        this.phase = this.random.nextFloat() * Mth.TWO_PI;
        this.roll = this.phase;
        this.oRoll = this.roll;
        this.alpha = 0.0F;
        this.hasPhysics = true;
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

        float spd = ClientWindState.getEffectiveSpeed(1.0F);
        float dx = ClientWindState.getDirX(1.0F);
        float dz = ClientWindState.getDirZ(1.0F);
        float t = this.age * this.swirlFreq + this.phase;

        double targetVx = dx * spd * this.windFollow - dz * Mth.sin(t) * this.swirlAmp;
        double targetVz = dz * spd * this.windFollow + dx * Mth.sin(t) * this.swirlAmp;
        this.xd = Mth.lerp(0.14, this.xd, targetVx);
        this.zd = Mth.lerp(0.14, this.zd, targetVz);
        this.yd += Mth.cos(t * 1.15F) * this.swirlAmp * 0.22 - this.gravity * 0.04;
        this.yd = Mth.clamp(this.yd, -0.18, 0.14);

        this.roll += this.spinRate * (0.45F + spd * 0.75F);

        this.move(this.xd, this.yd, this.zd);
        if (this.onGround && this.age < this.lifetime - 12 && this.random.nextFloat() < 0.25F) {
            this.age = Math.max(this.age, this.lifetime - 10);
        }

        float p = this.age / (float) this.lifetime;
        float fadeIn = Mth.clamp(p / 0.14F, 0.0F, 1.0F);
        float fadeOut = Mth.clamp((1.0F - p) / 0.22F, 0.0F, 1.0F);
        this.alpha = this.baseAlpha * fadeIn * fadeOut;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static class LeafProvider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public LeafProvider(SpriteSet sprites) { this.sprites = sprites; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel lvl, double x, double y, double z, double r, double g, double b) {
            WindDebrisParticle p = new WindDebrisParticle(lvl, x, y, z, 0, -0.02, 0,
                sprites, 0.095F + lvl.random.nextFloat() * 0.055F, 65 + lvl.random.nextInt(45),
                0.28F, 0.94F, 0.34F, 0.055F, 0.16F, (lvl.random.nextBoolean() ? 1 : -1) * 0.14F);
            p.setColor((float) Mth.clamp(r, 0.08, 1.0), (float) Mth.clamp(g, 0.08, 1.0), (float) Mth.clamp(b, 0.08, 1.0));
            return p;
        }
    }

    public static class PetalProvider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public PetalProvider(SpriteSet sprites) { this.sprites = sprites; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel lvl, double x, double y, double z, double vx, double vy, double vz) {
            return new WindDebrisParticle(lvl, x, y, z, vx, -0.014, vz,
                sprites, 0.075F + lvl.random.nextFloat() * 0.04F, 75 + lvl.random.nextInt(50),
                0.16F, 0.92F, 0.30F, 0.068F, 0.18F, (lvl.random.nextBoolean() ? 1 : -1) * 0.18F);
        }
    }

    public static class PollenProvider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public PollenProvider(SpriteSet sprites) { this.sprites = sprites; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel lvl, double x, double y, double z, double vx, double vy, double vz) {
            WindDebrisParticle p = new WindDebrisParticle(lvl, x, y, z, vx, 0.004, vz,
                sprites, 0.045F + lvl.random.nextFloat() * 0.025F, 70 + lvl.random.nextInt(50),
                0.015F, 0.65F, 0.18F, 0.032F, 0.12F, 0.03F);
            p.setColor(1.0F, 0.96F, 0.78F);
            return p;
        }
    }

    public static class SandProvider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public SandProvider(SpriteSet sprites) { this.sprites = sprites; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel lvl, double x, double y, double z, double vx, double vy, double vz) {
            WindDebrisParticle p = new WindDebrisParticle(lvl, x, y, z, vx, vy, vz,
                sprites, 0.055F + lvl.random.nextFloat() * 0.045F, 26 + lvl.random.nextInt(20),
                0.09F, 0.78F, 0.56F, 0.045F, 0.24F, 0.22F);
            p.setColor(0.92F, 0.80F, 0.56F);
            return p;
        }
    }

    public static class SnowProvider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public SnowProvider(SpriteSet sprites) { this.sprites = sprites; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel lvl, double x, double y, double z, double vx, double vy, double vz) {
            return new WindDebrisParticle(lvl, x, y, z, vx, -0.02, vz,
                sprites, 0.085F + lvl.random.nextFloat() * 0.06F, 32 + lvl.random.nextInt(24),
                0.10F, 0.72F, 0.48F, 0.062F, 0.20F, 0.10F);
        }
    }

    public static class SprayProvider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public SprayProvider(SpriteSet sprites) { this.sprites = sprites; }
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel lvl, double x, double y, double z, double vx, double vy, double vz) {
            WindDebrisParticle p = new WindDebrisParticle(lvl, x, y, z, vx, 0.045, vz,
                sprites, 0.065F + lvl.random.nextFloat() * 0.045F, 22 + lvl.random.nextInt(16),
                0.22F, 0.62F, 0.42F, 0.035F, 0.22F, 0.08F);
            p.setColor(0.86F, 0.95F, 1.0F);
            return p;
        }
    }
}
