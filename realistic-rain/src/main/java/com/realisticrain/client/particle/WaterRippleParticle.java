package com.realisticrain.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * True flat horizontal concentric water ripple rendered on the XZ plane
 * so ripples sit flush on lakes, rivers, cauldrons, and rain puddles.
 */
public class WaterRippleParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final float maxScale;

    protected WaterRippleParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        this.xd = 0.0;
        this.yd = 0.0;
        this.zd = 0.0;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.lifetime = 11 + this.random.nextInt(7);
        this.maxScale = 0.24F + this.random.nextFloat() * 0.20F;
        this.quadSize = 0.06F;
        this.setColor(0.86F, 0.94F, 1.0F);
        this.alpha = 0.68F;
        this.setSpriteFromAge(sprites);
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
        float t = (float) this.age / (float) this.lifetime;
        // Ease-out expansion like real capillary water ripples
        float eased = 1.0F - (1.0F - t) * (1.0F - t);
        this.quadSize = 0.05F + this.maxScale * eased;
        this.alpha = (1.0F - t) * 0.66F;
        this.setSpriteFromAge(this.sprites);
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
        Vec3 camPos = camera.getPosition();
        float cx = (float) (Mth.lerp(partialTicks, this.xo, this.x) - camPos.x());
        float cy = (float) (Mth.lerp(partialTicks, this.yo, this.y) - camPos.y());
        float cz = (float) (Mth.lerp(partialTicks, this.zo, this.z) - camPos.z());

        float size = this.getQuadSize(partialTicks);
        float u0 = this.getU0();
        float u1 = this.getU1();
        float v0 = this.getV0();
        float v1 = this.getV1();
        int light = this.getLightColor(partialTicks);

        // Flat upward-facing horizontal quad (counter-clockwise looking from +Y down)
        buffer.vertex(cx - size, cy, cz - size).uv(u0, v0).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
        buffer.vertex(cx - size, cy, cz + size).uv(u0, v1).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
        buffer.vertex(cx + size, cy, cz + size).uv(u1, v1).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
        buffer.vertex(cx + size, cy, cz - size).uv(u1, v0).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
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
            return new WaterRippleParticle(level, x, y, z, this.sprites);
        }
    }
}
