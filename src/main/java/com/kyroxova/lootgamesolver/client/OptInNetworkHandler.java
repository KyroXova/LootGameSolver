package com.kyroxova.lootgamesolver.client;

import net.minecraft.entity.player.EntityPlayerMP;

import com.kyroxova.lootgamesolver.config.LootGameSolverConfig;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;
import cpw.mods.fml.common.network.FMLEventChannel;
import cpw.mods.fml.common.network.FMLNetworkEvent.ClientConnectedToServerEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent.ClientCustomPacketEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent.ClientDisconnectionFromServerEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Handles server-side opt-in packets and resets opt-in state across server connections. */
public final class OptInNetworkHandler {

    private static FMLEventChannel channel;

    public static void register() {
        if (channel != null) return;
        channel = NetworkRegistry.INSTANCE.newEventDrivenChannel(ServerOptInGate.OPT_IN_CHANNEL);
        OptInNetworkHandler handler = new OptInNetworkHandler();
        channel.register(handler);
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(handler);
    }

    @SubscribeEvent
    public void onClientPacket(ClientCustomPacketEvent event) {
        if (event == null || event.packet == null) return;
        ByteBuf payload = event.packet.payload();
        byte[] data = new byte[payload.readableBytes()];
        payload.readBytes(data);
        if (ServerOptInGate.isOptInPayloadAllowed(data)) ServerOptInGate.markServerOptedIn();
        else ServerOptInGate.reset();
    }

    @SubscribeEvent
    public void onClientConnect(ClientConnectedToServerEvent event) {
        ServerOptInGate.reset();
    }

    @SubscribeEvent
    public void onClientDisconnect(ClientDisconnectionFromServerEvent event) {
        ServerOptInGate.reset();
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerLoggedInEvent event) {
        if (channel == null || !LootGameSolverConfig.serverAllowAutomation) return;
        if (!(event.player instanceof EntityPlayerMP)) return;
        ByteBuf buf = Unpooled.buffer(1);
        buf.writeByte(1);
        channel.sendTo(new FMLProxyPacket(buf, ServerOptInGate.OPT_IN_CHANNEL), (EntityPlayerMP) event.player);
    }
}
