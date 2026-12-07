package com.kyroxova.lootgamesolver.client.storage;

import net.minecraft.client.Minecraft;

/** Tracks bounded cursor-clearing, hurt-time, and screen-closing waits for storage containers. */
final class StorageScreenWait {

    static final int MAX_WAIT_TICKS = 40;
    private int cursorWait;
    private int closeWait;
    private int hurtWait;

    enum State {
        CLEAR,
        WAITING,
        TIMED_OUT
    }

    State checkPreconditions(Minecraft mc, boolean checkCursor) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null || mc.playerController == null) {
            return State.TIMED_OUT;
        }
        State hurt = checkHurt(mc.thePlayer.hurtTime);
        if (hurt != State.CLEAR) return hurt;
        if (checkCursor) return checkCursorClear(mc.thePlayer.inventory.getItemStack() != null);
        return State.CLEAR;
    }

    State checkHurt(int hurtTime) {
        if (hurtTime > 0) return ++hurtWait > MAX_WAIT_TICKS ? State.TIMED_OUT : State.WAITING;
        hurtWait = 0;
        return State.CLEAR;
    }

    State checkCursorClear(boolean hasCursorStack) {
        if (hasCursorStack) return ++cursorWait > MAX_WAIT_TICKS ? State.TIMED_OUT : State.WAITING;
        cursorWait = 0;
        return State.CLEAR;
    }

    State checkScreenClosed(boolean screenOpen, Runnable closeAction) {
        if (screenOpen) {
            if (closeWait == 0 && closeAction != null) closeAction.run();
            return ++closeWait > MAX_WAIT_TICKS ? State.TIMED_OUT : State.WAITING;
        }
        closeWait = 0;
        return State.CLEAR;
    }

    State waitScreenClosed(Minecraft mc) {
        boolean open = mc.currentScreen != null || mc.thePlayer.openContainer != mc.thePlayer.inventoryContainer;
        return checkScreenClosed(open, () -> closeScreenIfCursorEmpty(mc));
    }

    static void closeScreenIfCursorEmpty(Minecraft mc) {
        if (mc != null && mc.thePlayer != null
            && mc.thePlayer.inventory != null
            && canCloseScreen(mc.thePlayer.inventory.getItemStack() != null)) {
            mc.thePlayer.closeScreen();
        }
    }

    static boolean canCloseScreen(boolean hasCursorStack) {
        return !hasCursorStack;
    }

    void reset() {
        cursorWait = 0;
        closeWait = 0;
        hurtWait = 0;
    }
}
