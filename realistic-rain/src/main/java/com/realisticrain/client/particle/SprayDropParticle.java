package com.realisticrain.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/**
 * Fine ballistic spray / dripping droplet for puddle footsteps, jumping splashes,
 * heavy storm spray, and wet players/mobs dripping indoors.
 */
public class SprayDropParticle extends TextureSheetParticle {
    protected SprayDropParticle(ClientLevel level, double x, double y, double z,
                                double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z, vx, vy, vz);
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.gravity = 0.032F;
        this.hasPhysics = true;
        this.lifetime = 12 + this.random.nextInt(12);
        this.quadSize = 0.038F + this.random.nextFloat() * 0.028F;
        this.setColor(0.84F, 0.93F, 1.0F);
        this.alpha = 0.78F;
        this.pickSprite(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.onGround) {
            this.remove();
            return;
        }
        float t = (float) this.age / (float) this.lifetime;
        this.alpha = (1.0F - t * t) * 0.78F;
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
            return new SprayDropParticle(level, x, y, z, vx, vy, vz, this.sprites);
        }
    }
}
