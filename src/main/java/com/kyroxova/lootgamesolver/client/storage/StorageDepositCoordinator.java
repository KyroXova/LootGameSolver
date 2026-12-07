package com.kyroxova.lootgamesolver.client.storage;

import net.minecraft.client.Minecraft;

/** Alternates marked storage and bag unloading until all withdrawn contents are stored. */
public final class StorageDepositCoordinator {

    public enum Result {
        WORKING,
        COMPLETE,
        FAILED
    }

    private enum Phase {
        DEPOSIT,
        UNLOAD,
        FINAL_DEPOSIT,
        COMPLETE,
        FAILED
    }

    private final String[] targets;
    private final InventoryBaseline baseline;
    private final StorageLootLedger ledger = new StorageLootLedger();
    private final BackpackStorageUnload bags;
    private final java.util.Map<String, java.util.List<net.minecraft.item.ItemStack>> rejectedTypesByTarget = new java.util.HashMap<String, java.util.List<net.minecraft.item.ItemStack>>();
    private MarkedStorageDeposit deposit;
    private Phase phase = Phase.UNLOAD;
    private boolean needsSpace;
    private BogoDropOffBridge.Session bogo;
    private int bogoWait;
    private int bogoSettle;
    private int bogoCooldown;
    private int bogoThrottleRetries;
    private int bogoFreeBefore;
    private boolean bogoAttemptedThisPass;
    private java.util.List<net.minecraft.item.ItemStack> bogoBeforeStacks;

    public StorageDepositCoordinator(String[] targets, InventoryBaseline baseline) {
        this.targets = targets.clone();
        this.baseline = baseline;
        bags = new BackpackStorageUnload(baseline, ledger);
    }

    public Result tick(Minecraft mc) {
        if (phase == Phase.COMPLETE) return Result.COMPLETE;
        if (phase == Phase.FAILED) return Result.FAILED;
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) return fail(mc);
        if (phase == Phase.UNLOAD) {
            BackpackStorageUnload.Result result = bags.tick(mc);
            if (result == BackpackStorageUnload.Result.FAILED) return fail(mc);
            if (result == BackpackStorageUnload.Result.NEED_DEPOSIT) {
                needsSpace = true;
                phase = Phase.DEPOSIT;
            } else if (result == BackpackStorageUnload.Result.DONE) phase = Phase.FINAL_DEPOSIT;
            return Result.WORKING;
        }
        if (bogo != null || bogoCooldown > 0) return tickBogoFallback(mc);
        if (deposit == null && !VerifiedStorageTransfer.hasMovable(mc, ledger, baseline)) {
            if (needsSpace || (phase == Phase.FINAL_DEPOSIT && !ledger.empty())) return fail(mc);
            if (phase == Phase.FINAL_DEPOSIT) {
                phase = Phase.COMPLETE;
                return Result.COMPLETE;
            }
            phase = Phase.UNLOAD;
            return Result.WORKING;
        }
        if (deposit == null) deposit = new MarkedStorageDeposit(mc, targets, ledger, baseline, rejectedTypesByTarget);
        MarkedStorageDeposit.Result result = deposit.tick(mc);
        if (result == MarkedStorageDeposit.Result.WORKING) return Result.WORKING;
        if (shouldResumeUnloading(result, phase == Phase.FINAL_DEPOSIT, deposit.moved())) {
            deposit = null;
            needsSpace = false;
            bogoAttemptedThisPass = false;
            phase = Phase.UNLOAD;
            return Result.WORKING;
        }
        if (canCompleteFinalDeposit(
            result,
            phase == Phase.FINAL_DEPOSIT,
            ledger.empty(),
            VerifiedStorageTransfer.hasMovable(mc, ledger, baseline))) {
            deposit = null;
            needsSpace = false;
            phase = Phase.COMPLETE;
            return Result.COMPLETE;
        }
        if (result == MarkedStorageDeposit.Result.FULL_OR_UNAVAILABLE && !bogoAttemptedThisPass
            && BogoDropOffBridge.available()
            && BogoDropOffBridge.safeToRequest(mc)) {
            bogoAttemptedThisPass = true;
            deposit = null;
            if (startBogoFallback(mc)) return Result.WORKING;
        }
        if (result != MarkedStorageDeposit.Result.DONE || (needsSpace && deposit.moved() == 0)) return fail(mc);
        deposit = null;
        needsSpace = false;
        bogoAttemptedThisPass = false;
        if (phase == Phase.FINAL_DEPOSIT) {
            if (!ledger.empty()) return fail(mc);
            phase = Phase.COMPLETE;
            return Result.COMPLETE;
        }
        phase = Phase.UNLOAD;
        return Result.WORKING;
    }

    private boolean startBogoFallback(Minecraft mc) {
        if (mc.currentScreen != null) return false;
        bogoFreeBefore = countFreeInventorySlots(mc);
        bogoBeforeStacks = snapshotMovableStacks(mc);
        bogoWait = 0;
        bogoSettle = 0;
        bogo = new BogoDropOffBridge.Session();
        if (bogo.start()) return true;
        bogo = null;
        bogoBeforeStacks = null;
        return false;
    }

    private Result tickBogoFallback(Minecraft mc) {
        if (bogoCooldown > 0) {
            if (--bogoCooldown == 0 && !startBogoFallback(mc)) return fail(mc);
            return Result.WORKING;
        }
        int response = bogo.response();
        if (response < 0) {
            bogo.close();
            bogo = null;
            bogoBeforeStacks = null;
            if (++bogoThrottleRetries > 3) return fail(mc);
            bogoCooldown = 40;
            return Result.WORKING;
        }
        if (++bogoWait > 200) {
            bogo.close();
            bogo = null;
            bogoBeforeStacks = null;
            return fail(mc);
        }
        if (response == 0 || ++bogoSettle < 5) return Result.WORKING;
        bogo.close();
        bogo = null;
        bogoThrottleRetries = 0;
        reconcileBogoDepositedLedger(mc);
        int freeAfter = countFreeInventorySlots(mc);
        boolean movableLeft = VerifiedStorageTransfer.hasMovable(mc, ledger, baseline);
        if (!movableLeft && ledger.empty()) {
            needsSpace = false;
            if (phase == Phase.FINAL_DEPOSIT) {
                phase = Phase.COMPLETE;
                return Result.COMPLETE;
            }
            bogoAttemptedThisPass = false;
            phase = Phase.UNLOAD;
            return Result.WORKING;
        }
        if (phase != Phase.FINAL_DEPOSIT && freeAfter > bogoFreeBefore) {
            needsSpace = false;
            bogoAttemptedThisPass = false;
            phase = Phase.UNLOAD;
            return Result.WORKING;
        }
        return fail(mc);
    }

    private java.util.List<net.minecraft.item.ItemStack> snapshotMovableStacks(Minecraft mc) {
        java.util.List<net.minecraft.item.ItemStack> snapshot = new java.util.ArrayList<net.minecraft.item.ItemStack>();
        int reserve = TrashCleanup.findBuildingReserveSlot(mc);
        for (int i = 9; i < 36; i++) {
            net.minecraft.item.ItemStack stack = mc.thePlayer.inventory.getStackInSlot(i);
            if (VerifiedStorageTransfer.movable(i, stack, reserve, ledger, baseline)) snapshot.add(stack.copy());
        }
        return snapshot;
    }

    private void reconcileBogoDepositedLedger(Minecraft mc) {
        if (bogoBeforeStacks == null) return;
        java.util.List<net.minecraft.item.ItemStack> after = snapshotMovableStacks(mc);
        java.util.List<net.minecraft.item.ItemStack> unique = new java.util.ArrayList<net.minecraft.item.ItemStack>();
        for (net.minecraft.item.ItemStack stack : bogoBeforeStacks) {
            if (!VerifiedStorageTransfer.containsItemType(unique, stack)) unique.add(stack);
        }
        for (net.minecraft.item.ItemStack type : unique) {
            int beforeCount = sumMatching(bogoBeforeStacks, type);
            int afterCount = sumMatching(after, type);
            int removed = beforeCount - afterCount;
            if (removed > 0) ledger.deposited(type, removed);
        }
        bogoBeforeStacks = null;
    }

    private static int sumMatching(java.util.List<net.minecraft.item.ItemStack> stacks,
        net.minecraft.item.ItemStack type) {
        int total = 0;
        for (net.minecraft.item.ItemStack stack : stacks) {
            if (stack.isItemEqual(type) && net.minecraft.item.ItemStack.areItemStackTagsEqual(stack, type))
                total += stack.stackSize;
        }
        return total;
    }

    private static int countFreeInventorySlots(Minecraft mc) {
        int free = 0;
        for (int i = 9; i < 36; i++) {
            if (mc.thePlayer.inventory.getStackInSlot(i) == null) free++;
        }
        return free;
    }

    static boolean shouldResumeUnloading(MarkedStorageDeposit.Result result, boolean finalDeposit, int moved) {
        return result == MarkedStorageDeposit.Result.FULL_OR_UNAVAILABLE && !finalDeposit && moved > 0;
    }

    static boolean canCompleteFinalDeposit(MarkedStorageDeposit.Result result, boolean finalDeposit,
        boolean ledgerEmpty, boolean hasMovable) {
        return finalDeposit && result == MarkedStorageDeposit.Result.FULL_OR_UNAVAILABLE && ledgerEmpty && !hasMovable;
    }

    private Result fail(Minecraft mc) {
        if (bogo != null) {
            bogo.close();
            bogo = null;
        }
        bogoCooldown = 0;
        if (deposit != null) deposit.cancel(mc);
        bags.cancel(mc);
        phase = Phase.FAILED;
        return Result.FAILED;
    }

    public void cancel(Minecraft mc) {
        fail(mc);
    }
}
