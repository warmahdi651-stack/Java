package com.realisticwind.network;

import com.realisticwind.RealisticWindMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

public final class WindNetwork {
    private static final String PROTOCOL = "1";
    private static SimpleChannel channel;

    public static void register() {
        channel = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RealisticWindMod.MOD_ID, "main"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals
        );
        channel.registerMessage(0, WindSyncPacket.class,
            WindSyncPacket::encode, WindSyncPacket::decode, WindSyncPacket::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void sendToPlayer(ServerPlayer player, WindSyncPacket packet) {
        if (channel != null) {
            channel.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }

    public static void sendToDimension(ServerLevel level, WindSyncPacket packet) {
        if (channel != null) {
            channel.send(PacketDistributor.DIMENSION.with(level::dimension), packet);
        }
    }

    private WindNetwork() {}
}
