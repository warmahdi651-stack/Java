package com.realisticrain.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * Full-bright warm glowing firefly that drifts lazily over damp grass, forests,
 * and puddles during dusk and night after a rain shower clears.
 */
public class FireflyParticle extends TextureSheetParticle {
    private final float phase;
    private final float blinkSpeed;
    private final float baseSize;

    protected FireflyParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.pickSprite(sprites);
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.lifetime = 90 + this.random.nextInt(110);
        this.phase = this.random.nextFloat() * Mth.TWO_PI;
        this.blinkSpeed = 0.09F + this.random.nextFloat() * 0.08F;
        this.baseSize = 0.075F + this.random.nextFloat() * 0.055F;
        this.quadSize = this.baseSize;
        // Subtle warm variation between golden-amber and soft chartreuse-lime
        float warm = this.random.nextFloat();
        this.setColor(Mth.lerp(warm, 0.78F, 1.00F), Mth.lerp(warm, 1.00F, 0.90F), Mth.lerp(warm, 0.42F, 0.34F));
        this.alpha = 0.0F;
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

        float t = this.age;
        this.xd = Mth.sin(t * 0.06F + this.phase) * 0.016;
        this.yd = Mth.cos(t * 0.085F + this.phase * 1.7F) * 0.008 + 0.0012;
        this.zd = Mth.cos(t * 0.055F + this.phase * 0.8F) * 0.016;
        this.move(this.xd, this.yd, this.zd);

        float lifeFrac = (float) this.age / (float) this.lifetime;
        float lifeEnv = Mth.sin(lifeFrac * Mth.PI);
        float blink = 0.5F + 0.5F * Mth.sin(t * this.blinkSpeed + this.phase);
        blink = blink * blink;
        this.alpha = Mth.clamp(lifeEnv * (0.18F + 0.78F * blink), 0.0F, 0.95F);
        this.quadSize = this.baseSize * (0.78F + 0.34F * blink);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return LightTexture.FULL_BRIGHT;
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
            return new FireflyParticle(level, x, y, z, this.sprites);
        }
    }
}
