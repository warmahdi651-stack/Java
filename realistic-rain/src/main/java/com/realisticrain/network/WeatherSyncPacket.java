package com.realisticrain.network;

import com.realisticrain.client.ClientWeatherState;
import com.realisticrain.weather.RainStage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class WeatherSyncPacket {
    public final int stageOrdinal;
    public final float intensity;
    public final float wetness;
    public final float windSpeed;
    public final float windAngle;
    public final float rainbowStrength;
    public final float floodIntensity;
    public final float floodAngle;
    public final float lightningFlash;
    public final double lightningX;
    public final double lightningZ;

    public WeatherSyncPacket(int stageOrdinal, float intensity, float wetness,
                             float windSpeed, float windAngle, float rainbowStrength,
                             float floodIntensity, float floodAngle,
                             float lightningFlash, double lightningX, double lightningZ) {
        this.stageOrdinal = stageOrdinal;
        this.intensity = intensity;
        this.wetness = wetness;
        this.windSpeed = windSpeed;
        this.windAngle = windAngle;
        this.rainbowStrength = rainbowStrength;
        this.floodIntensity = floodIntensity;
        this.floodAngle = floodAngle;
        this.lightningFlash = lightningFlash;
        this.lightningX = lightningX;
        this.lightningZ = lightningZ;
    }

    public static void encode(WeatherSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.stageOrdinal);
        buf.writeFloat(msg.intensity);
        buf.writeFloat(msg.wetness);
        buf.writeFloat(msg.windSpeed);
        buf.writeFloat(msg.windAngle);
        buf.writeFloat(msg.rainbowStrength);
        buf.writeFloat(msg.floodIntensity);
        buf.writeFloat(msg.floodAngle);
        buf.writeFloat(msg.lightningFlash);
        buf.writeDouble(msg.lightningX);
        buf.writeDouble(msg.lightningZ);
    }

    public static WeatherSyncPacket decode(FriendlyByteBuf buf) {
        return new WeatherSyncPacket(
            buf.readVarInt(),
            buf.readFloat(),
            buf.readFloat(),
            buf.readFloat(),
            buf.readFloat(),
            buf.readFloat(),
            buf.readFloat(),
            buf.readFloat(),
            buf.readFloat(),
            buf.readDouble(),
            buf.readDouble()
        );
    }

    public static void handle(WeatherSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
            ClientWeatherState.applySync(
                RainStage.fromOrdinal(msg.stageOrdinal),
                msg.intensity,
                msg.wetness,
                msg.windSpeed,
                msg.windAngle,
                msg.rainbowStrength,
                msg.floodIntensity,
                msg.floodAngle,
                msg.lightningFlash,
                msg.lightningX,
                msg.lightningZ
            )
        ));
        ctx.setPacketHandled(true);
    }
}
