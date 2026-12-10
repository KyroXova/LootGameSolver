package com.kyroxova.lootgamesolver.client;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ChatComponentText;

import com.kyroxova.lootgamesolver.BuildFlavor;

/** Controls whether automated solving and Baritone pathfinding are permitted in the current world. */
public final class ServerOptInGate {

    public static final String OPT_IN_CHANNEL = "lootgamesolver:optin";
    private static final long NOTICE_COOLDOWN_MS = 3000L;

    private static volatile boolean serverOptedIn;
    private static long lastNoticeMs;

    private ServerOptInGate() {}

    public static boolean isAutomationAllowed(Minecraft mc) {
        return isAutomationAllowed(
            BuildFlavor.REQUIRE_SERVER_OPT_IN,
            mc != null && mc.theWorld != null,
            mc != null && mc.isSingleplayer(),
            serverOptedIn);
    }

    public static boolean isAutomationAllowed(boolean requireOptIn, boolean hasWorld, boolean singleplayer,
        boolean optedIn) {
        if (!requireOptIn) return true;
        if (!hasWorld) return false;
        if (singleplayer) return true;
        return optedIn;
    }

    public static boolean isOptInPayloadAllowed(byte[] data) {
        return data == null || data.length == 0 || data[0] != 0;
    }

    public static boolean isServerOptedIn() {
        return serverOptedIn;
    }

    public static void markServerOptedIn() {
        serverOptedIn = true;
    }

    public static void reset() {
        serverOptedIn = false;
    }

    public static void notifyOptInRequired(Minecraft mc) {
        if (mc == null || mc.thePlayer == null) return;
        long now = System.currentTimeMillis();
        if (now - lastNoticeMs < NOTICE_COOLDOWN_MS) return;
        lastNoticeMs = now;
        mc.thePlayer.addChatMessage(
            new ChatComponentText(
                "\u00a7e[LootGameSolver] Automation and Baritone pathfinding are disabled on multiplayer servers unless the server opts in."));
    }
}
