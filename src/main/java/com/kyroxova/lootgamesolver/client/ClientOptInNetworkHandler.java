package com.kyroxova.lootgamesolver.client;

import com.kyroxova.lootgamesolver.network.OptInChannel;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent.ClientConnectedToServerEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent.ClientCustomPacketEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent.ClientDisconnectionFromServerEvent;
import io.netty.buffer.ByteBuf;

/** Client-only listener for server-side opt-in packets and connection state resets. */
public final class ClientOptInNetworkHandler {

    private static boolean registered;

    private ClientOptInNetworkHandler() {}

    public static void register() {
        if (registered) return;
        registered = true;
        ClientOptInNetworkHandler handler = new ClientOptInNetworkHandler();
        OptInChannel.channel()
            .register(handler);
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
}
