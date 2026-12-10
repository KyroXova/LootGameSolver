package com.kyroxova.lootgamesolver.network;

import net.minecraft.entity.player.EntityPlayerMP;

import com.kyroxova.lootgamesolver.config.LootGameSolverConfig;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;
import cpw.mods.fml.common.network.FMLEventChannel;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.internal.FMLProxyPacket;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Common network channel for server-side automation opt-in signaling. */
public final class OptInChannel {

    public static final String CHANNEL_NAME = "lootgamesolver:optin";

    private static FMLEventChannel channel;

    private OptInChannel() {}

    public static FMLEventChannel channel() {
        if (channel == null) {
            channel = NetworkRegistry.INSTANCE.newEventDrivenChannel(CHANNEL_NAME);
        }
        return channel;
    }

    public static void registerServer() {
        channel();
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(new ServerHandler());
    }

    public static final class ServerHandler {

        @SubscribeEvent
        public void onPlayerLoggedIn(PlayerLoggedInEvent event) {
            if (!LootGameSolverConfig.serverAllowAutomation) return;
            if (!(event.player instanceof EntityPlayerMP)) return;
            ByteBuf buf = Unpooled.buffer(1);
            buf.writeByte(1);
            channel().sendTo(new FMLProxyPacket(buf, CHANNEL_NAME), (EntityPlayerMP) event.player);
        }
    }
}
