package com.realisticwind.network;

import com.realisticwind.client.ClientWindState;
import com.realisticwind.weather.WindStage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class WindSyncPacket {
    public final int stageOrdinal;
    public final float speed;
    public final float angle;
    public final float gustPulse;
    public final boolean freshGust;

    public WindSyncPacket(int stageOrdinal, float speed, float angle, float gustPulse, boolean freshGust) {
        this.stageOrdinal = stageOrdinal;
        this.speed = speed;
        this.angle = angle;
        this.gustPulse = gustPulse;
        this.freshGust = freshGust;
    }

    public static void encode(WindSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.stageOrdinal);
        buf.writeFloat(msg.speed);
        buf.writeFloat(msg.angle);
        buf.writeFloat(msg.gustPulse);
        buf.writeBoolean(msg.freshGust);
    }

    public static WindSyncPacket decode(FriendlyByteBuf buf) {
        return new WindSyncPacket(
            buf.readVarInt(),
            buf.readFloat(),
            buf.readFloat(),
            buf.readFloat(),
            buf.readBoolean()
        );
    }

    public static void handle(WindSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
            ClientWindState.applySync(
                WindStage.fromOrdinal(msg.stageOrdinal),
                msg.speed,
                msg.angle,
                msg.gustPulse,
                msg.freshGust
            )
        ));
        ctx.setPacketHandled(true);
    }
}
