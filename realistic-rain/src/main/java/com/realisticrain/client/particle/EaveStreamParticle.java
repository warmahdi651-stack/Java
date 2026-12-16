package com.realisticrain.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.realisticrain.block.ModBlocks;
import com.realisticrain.block.RainPuddleBlock;
import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.particle.ModParticles;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * Vertically elongated shimmering water-stream segment pouring off roof edges and corners
 * during heavy rain and storms, rendered as a sleek cylindrical vertical billboard.
 */
public class EaveStreamParticle extends TextureSheetParticle {
    protected EaveStreamParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.pickSprite(sprites);
        this.xd = ClientWeatherState.getWindX(1.0F) * 0.032 + (this.random.nextDouble() - 0.5) * 0.008;
        this.yd = -0.24 - this.random.nextDouble() * 0.08;
        this.zd = ClientWeatherState.getWindZ(1.0F) * 0.032 + (this.random.nextDouble() - 0.5) * 0.008;
        this.gravity = 0.075F;
        this.hasPhysics = true;
        this.setSize(0.02F, 0.02F);
        this.quadSize = 0.085F;
        this.lifetime = 32;
        this.setColor(0.84F, 0.94F, 1.0F);
        this.alpha = 0.62F;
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
        this.yd -= this.gravity;
        this.move(this.xd, this.yd, this.zd);
        this.xd *= 0.97;
        this.zd *= 0.97;

        BlockPos pos = BlockPos.containing(this.x, this.y, this.z);
        BlockState state = this.level.getBlockState(pos);
        FluidState fluid = state.getFluidState();

        if (fluid.is(FluidTags.LAVA)) {
            this.level.addParticle(ParticleTypes.SMOKE, this.x, this.y + 0.1, this.z, 0, 0.04, 0);
            this.remove();
            return;
        }
        boolean hitWater = fluid.is(FluidTags.WATER);
        boolean hitPuddle = state.is(ModBlocks.RAIN_PUDDLE.get());
        if (this.onGround || hitWater || hitPuddle) {
            double sy = hitPuddle ? pos.getY() + RainPuddleBlock.surfaceHeight(state) + 0.015
                : (hitWater ? pos.getY() + fluid.getHeight(this.level, pos) + 0.015 : this.y + 0.02);
            if (hitWater || hitPuddle) {
                this.level.addParticle(ModParticles.WATER_RIPPLE.get(), this.x, sy, this.z, 0, 0, 0);
            }
            this.level.addParticle(ModParticles.RAIN_SPLASH.get(), this.x, sy, this.z,
                (this.random.nextDouble() - 0.5) * 0.03, 0.025, (this.random.nextDouble() - 0.5) * 0.03);
            this.remove();
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
        Vec3 cam = camera.getPosition();
        float cx = (float) (Mth.lerp(partialTicks, this.xo, this.x) - cam.x());
        float cy = (float) (Mth.lerp(partialTicks, this.yo, this.y) - cam.y());
        float cz = (float) (Mth.lerp(partialTicks, this.zo, this.z) - cam.z());

        float len = Mth.sqrt(cx * cx + cz * cz);
        if (len < 0.05F) return;
        float halfW = 0.045F;
        float px = (-cz / len) * halfW;
        float pz = (cx / len) * halfW;
        float halfH = 0.28F;
        float tiltX = (float) (-this.xd * 0.9);
        float tiltZ = (float) (-this.zd * 0.9);

        float u0 = this.getU0(), u1 = this.getU1();
        float v0 = this.getV0(), v1 = this.getV1();
        int light = this.getLightColor(partialTicks);

        buffer.vertex(cx - px, cy - halfH, cz - pz).uv(u0, v1).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
        buffer.vertex(cx + px, cy - halfH, cz + pz).uv(u1, v1).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
        buffer.vertex(cx + px + tiltX, cy + halfH, cz + pz + tiltZ).uv(u1, v0).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
        buffer.vertex(cx - px + tiltX, cy + halfH, cz - pz + tiltZ).uv(u0, v0).color(this.rCol, this.gCol, this.bCol, this.alpha).uv2(light).endVertex();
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
            return new EaveStreamParticle(level, x, y, z, this.sprites);
        }
    }
}
