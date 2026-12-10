package com.kyroxova.lootgamesolver.proxy;

import net.minecraftforge.common.MinecraftForge;

import com.kyroxova.lootgamesolver.client.ClientHooks;
import com.kyroxova.lootgamesolver.client.ClientOptInNetworkHandler;
import com.kyroxova.lootgamesolver.client.Keybinds;
import com.kyroxova.lootgamesolver.client.storage.StorageCommand;

import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;

public final class ClientProxy extends CommonProxy {

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        super.preInit(event);
        Keybinds.register();
    }

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        ClientOptInNetworkHandler.register();
        com.kyroxova.lootgamesolver.client.BaritoneNavigationBridge.disableChatCommands();
        net.minecraftforge.client.ClientCommandHandler.instance.registerCommand(new StorageCommand());
        ClientHooks hooks = new ClientHooks();
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(hooks);
        MinecraftForge.EVENT_BUS.register(hooks);
        MinecraftForge.EVENT_BUS.register(hooks.getWorldRenderer());
    }
}
