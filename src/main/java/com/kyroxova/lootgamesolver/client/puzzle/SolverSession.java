package com.kyroxova.lootgamesolver.client.puzzle;

import java.util.Collections;
import java.util.List;

import net.minecraft.client.Minecraft;

import com.kyroxova.lootgamesolver.client.storage.InventoryProtection;
import com.kyroxova.lootgamesolver.client.storage.InventoryToolTransfer;
import com.kyroxova.lootgamesolver.config.LootGameSolverConfig;
import com.kyroxova.lootgamesolver.core.ActionPlanner;
import com.kyroxova.lootgamesolver.core.CellPosition;
import com.kyroxova.lootgamesolver.core.MiniGame;
import com.kyroxova.lootgamesolver.core.SolveResult;
import com.kyroxova.lootgamesolver.core.SolverAction;
import com.kyroxova.lootgamesolver.minecraft.DetectedGame;
import com.kyroxova.lootgamesolver.minecraft.LootGamesBridge;
import com.kyroxova.lootgamesolver.solver.gol.GameOfLightSolver;
import com.kyroxova.lootgamesolver.solver.minesweeper.MinesweeperSolver;
import com.kyroxova.lootgamesolver.solver.sudoku.SudokuSolver;

public final class SolverSession {

    private final LootGamesBridge bridge = new LootGamesBridge();
    private final MinesweeperSolver minesweeperSolver = new MinesweeperSolver();
    private final SudokuSolver sudokuSolver = new SudokuSolver();
    private final GameOfLightSolver golSolver = new GameOfLightSolver();
    private final ActionPlanner planner = new ActionPlanner();
    private final int[][] optimisticSudokuValues = new int[9][9];
    private final PuzzleSessionIdentity puzzleIdentity = new PuzzleSessionIdentity();
    private ActionPlanner.Mode mode;
    private SolverAction activeAction;
    private List<SolverAction> activeActions;
    private List<SolverAction> cachedRenderActions;
    private DetectedGame currentSnapshot;
    private String lastSnapshotSignature;
    private String sudokuPuzzleSignature;
    private int sudokuValueBeforeClick = -1;
    private long lastActionAt;
    private String status = "Idle";
    private MiniGame game = MiniGame.UNKNOWN;
    private int queued;
    private int remainingClicksForActiveAction = 0;
    private boolean sudokuReverseClick;
    private boolean interactionPending;
    private boolean inventorySpaceNeeded;
    private int sudokuPreviousSlot = -1;
    private int sudokuAutomaticSlot = -1;
    private final InventoryToolTransfer sudokuTransfer = new InventoryToolTransfer();

    public static int calculateClicksNeeded(int curVal, int targetVal) {
        if (curVal == targetVal) return 0;
        int forward = (targetVal - curVal + 10) % 10;
        int reverse = (curVal - targetVal + 10) % 10;
        return Math.min(forward, reverse);
    }

    public static boolean shouldUseReverseSudokuClicks(int curVal, int targetVal) {
        if (curVal < 0 || curVal > 9 || targetVal <= 0 || targetVal > 9 || curVal == targetVal) return false;
        int forward = (targetVal - curVal + 10) % 10;
        int reverse = (curVal - targetVal + 10) % 10;
        return reverse < forward;
    }

    public static boolean shouldUseReverseSudokuClicks(int curVal, int targetVal, boolean canSneakInteract) {
        return canSneakInteract && shouldUseReverseSudokuClicks(curVal, targetVal);
    }

    public void invalidateDormantCache() {
        bridge.invalidateDormantCache();
    }

    public boolean needsInventorySpace() {
        return inventorySpaceNeeded;
    }

    public void clearInventorySpaceNeeded() {
        inventorySpaceNeeded = false;
    }

    public void start(ActionPlanner.Mode requestedMode) {
        if (!LootGameSolverConfig.enabled) {
            status = "Disabled in config";
            return;
        }
        bridge.invalidateDormantCache();
        cancel(
            "Preparing " + requestedMode.name()
                .toLowerCase());
        mode = requestedMode;
        advance();
    }

    public void tick() {
        tick(true);
    }

    public void tick(boolean allowInteraction) {
        bridge.tick();
        Minecraft client = Minecraft.getMinecraft();
        if (sudokuTransfer.active()) {
            if (!sudokuTransfer.tick(client)) cancel("Could not prepare an empty Sudoku slot");
            return;
        }
        DetectedGame detected = bridge.detect(mode != null);
        if (mode != null && detected != null) {
            PuzzleSessionIdentity.Change change = puzzleIdentity
                .update(detected.type, detected.game, minesweeperRound(detected));
            if (change == PuzzleSessionIdentity.Change.GAME) {
                currentSnapshot = detected;
                cancel("Puzzle changed; solver stopped");
                return;
            }
            if (change == PuzzleSessionIdentity.Change.ROUND) resetForNewRound();
        }
        currentSnapshot = detected;
        if (currentSnapshot == null) {
            cachedRenderActions = null;
            lastSnapshotSignature = null;
            if (mode != null) {
                cancel("No supported LootGames board nearby");
            }
            return;
        }

        game = currentSnapshot.type;
        if (currentSnapshot.type == MiniGame.MINESWEEPER
            && MinesweeperActionGuard.complete(currentSnapshot.minesweeper)) {
            resetForNewRound();
            status = "Board complete; waiting for next stage";
            return;
        }
        if (currentSnapshot.type == MiniGame.MINESWEEPER && activeAction != null
            && !currentSnapshot.minesweeper.contains(activeAction.position)) resetForNewRound();
        updateSudokuSignature(currentSnapshot);

        if (cachedRenderActions == null || !currentSnapshot.signature.equals(lastSnapshotSignature)) {
            cachedRenderActions = computeActionsForGame(currentSnapshot);
            lastSnapshotSignature = currentSnapshot.signature;
        }

        if (mode == null || !allowInteraction) return;

        long now = System.currentTimeMillis();
        if (now - lastActionAt < LootGameSolverConfig.clickDelayMs) return;

        if (activeAction == null || isActionComplete(currentSnapshot)) {
            interactionPending = false;
            inventorySpaceNeeded = false;
            advanceAuto(currentSnapshot);
        } else {
            send(currentSnapshot);
        }
    }

    private void updateSudokuSignature(DetectedGame snapshot) {
        if (snapshot.type == MiniGame.SUDOKU) {
            StringBuilder puzzle = new StringBuilder(81);
            for (int r = 0; r < 9; r++)
                for (int c = 0; c < 9; c++) puzzle.append((char) ('0' + snapshot.sudoku.get(r, c)));
            String signature = puzzle.toString();
            if (sudokuPuzzleSignature != null && !signature.equals(sudokuPuzzleSignature)) {
                activeAction = null;
                sudokuValueBeforeClick = -1;
                interactionPending = false;
                inventorySpaceNeeded = false;
                lastActionAt = 0L;
            }
            sudokuPuzzleSignature = signature;
        }
    }

    private void advance() {
        DetectedGame detected = bridge.detect(true);
        currentSnapshot = detected;
        if (detected != null) puzzleIdentity.update(detected.type, detected.game, minesweeperRound(detected));
        advanceAuto(detected);
    }

    private int minesweeperRound(DetectedGame snapshot) {
        return snapshot.type == MiniGame.MINESWEEPER ? bridge.currentMinesweeperLevel(snapshot.game) : -1;
    }

    private void resetForNewRound() {
        activeAction = null;
        activeActions = null;
        cachedRenderActions = null;
        lastSnapshotSignature = null;
        sudokuValueBeforeClick = -1;
        interactionPending = false;
        inventorySpaceNeeded = false;
        lastActionAt = 0L;
        remainingClicksForActiveAction = 0;
        sudokuReverseClick = false;
    }

    private void advanceAuto(DetectedGame snapshot) {
        currentSnapshot = snapshot;
        if (snapshot == null) {
            cancel("No supported LootGames board nearby");
            return;
        }
        game = snapshot.type;
        updateSudokuSignature(snapshot);
        applyOptimisticSudokuValues(snapshot);

        SolveResult result = snapshot.type == MiniGame.MINESWEEPER ? minesweeperSolver.solve(snapshot.minesweeper)
            : snapshot.type == MiniGame.SUDOKU ? sudokuSolver.solve(snapshot.sudoku) : golSolver.solve(snapshot.gol);
        List<SolverAction> actions = planner
            .plan(result, mode, LootGameSolverConfig.allowProbabilityMoves, LootGameSolverConfig.probabilityThreshold);
        Minecraft mc = Minecraft.getMinecraft();
        sortActionsByDistance(snapshot, actions, mc);

        activeActions = actions;
        cachedRenderActions = actions;
        lastSnapshotSignature = snapshot.signature;
        queued = actions.size();

        if (actions.isEmpty()) {
            handleEmptyActions(snapshot, result);
            return;
        }
        if (!prepareActiveAction(snapshot, actions.get(0), mc)) return;
        String actionName = activeAction.type == SolverAction.Type.REVEAL ? "Revealing"
            : activeAction.type == SolverAction.Type.FLAG ? "Flagging"
                : activeAction.type == SolverAction.Type.SET_VALUE ? "Setting " + activeAction.value : "Interacting";
        status = actionName + " (" + actions.size() + " remaining)";
        send(snapshot);
    }

    private void applyOptimisticSudokuValues(DetectedGame snapshot) {
        if (snapshot.type != MiniGame.SUDOKU || snapshot.sudokuPlayerValues == null) return;
        for (int r = 0; r < 9; r++) {
            for (int c = 0; c < 9; c++) {
                if (snapshot.sudokuPlayerValues[r][c] == optimisticSudokuValues[r][c]) {
                    optimisticSudokuValues[r][c] = 0;
                } else if (optimisticSudokuValues[r][c] != 0) {
                    snapshot.sudokuPlayerValues[r][c] = optimisticSudokuValues[r][c];
                }
                if (snapshot.sudoku != null && snapshot.sudokuPlayerValues[r][c] != 0) {
                    snapshot.sudoku.setPlayerValue(r, c, snapshot.sudokuPlayerValues[r][c]);
                }
            }
        }
    }

    private void sortActionsByDistance(DetectedGame snapshot, List<SolverAction> actions, Minecraft mc) {
        if (snapshot.type == MiniGame.GAME_OF_LIGHT || mc.thePlayer == null || actions.size() <= 1) return;
        final double px = mc.thePlayer.posX;
        final double py = mc.thePlayer.posY + mc.thePlayer.getEyeHeight();
        final double pz = mc.thePlayer.posZ;
        java.util.Collections.sort(actions, new java.util.Comparator<SolverAction>() {

            @Override
            public int compare(SolverAction a1, SolverAction a2) {
                int[] b1 = getBlockPos(a1.position);
                int[] b2 = getBlockPos(a2.position);
                if (b1 == null || b2 == null) return 0;
                double d1 = (b1[0] + 0.5D - px) * (b1[0] + 0.5D - px) + (b1[1] + 0.5D - py) * (b1[1] + 0.5D - py)
                    + (b1[2] + 0.5D - pz) * (b1[2] + 0.5D - pz);
                double d2 = (b2[0] + 0.5D - px) * (b2[0] + 0.5D - px) + (b2[1] + 0.5D - py) * (b2[1] + 0.5D - py)
                    + (b2[2] + 0.5D - pz) * (b2[2] + 0.5D - pz);
                return Double.compare(d1, d2);
            }
        });
    }

    private void handleEmptyActions(DetectedGame snapshot, SolveResult result) {
        activeAction = null;
        if (snapshot.type == MiniGame.SUDOKU && result.getStatus() == SolveResult.Status.SOLVED) {
            status = "All Sudoku numbers confirmed. Waiting for next stage...";
            return;
        }
        if (snapshot.type == MiniGame.GAME_OF_LIGHT && ("show_sequence".equals(snapshot.gol.getStageId())
            || "under_expanding".equals(snapshot.gol.getStageId()))) {
            status = "Watching sequence playback...";
            return;
        }
        if (mode == ActionPlanner.Mode.SINGLE_STEP) mode = null;
        if (result.getStatus() == SolveResult.Status.PROBABILISTIC) {
            status = !LootGameSolverConfig.allowProbabilityMoves ? "Guess: Disabled" : "Guess: Below safety threshold";
        } else {
            status = result.getMessage();
        }
    }

    private boolean prepareActiveAction(DetectedGame snapshot, SolverAction nextAction, Minecraft mc) {
        if (activeAction != null && nextAction.position.equals(activeAction.position)
            && remainingClicksForActiveAction > 0) {
            activeAction = nextAction;
            return true;
        }
        sudokuValueBeforeClick = -1;
        activeAction = nextAction;
        if (activeAction.type != SolverAction.Type.SET_VALUE) {
            remainingClicksForActiveAction = 1;
            sudokuReverseClick = false;
            return true;
        }
        int curVal = (snapshot.sudokuPlayerValues != null)
            ? snapshot.sudokuPlayerValues[activeAction.position.y][activeAction.position.x]
            : 0;
        remainingClicksForActiveAction = calculateClicksNeeded(curVal, activeAction.value);
        int[] block = getBlockPos(activeAction.position);
        if (mc.thePlayer != null && shouldUseReverseSudokuClicks(curVal, activeAction.value)
            && !prepareReverseSudokuHand(mc, block)) {
            return false;
        }
        net.minecraft.item.ItemStack held = mc.thePlayer == null ? null : mc.thePlayer.getHeldItem();
        boolean canSneakInteract = held == null || (block != null && mc.theWorld != null
            && held.getItem()
                .doesSneakBypassUse(mc.theWorld, block[0], block[1], block[2], mc.thePlayer));
        sudokuReverseClick = shouldUseReverseSudokuClicks(curVal, activeAction.value, canSneakInteract);
        if (!sudokuReverseClick) remainingClicksForActiveAction = (activeAction.value - curVal + 10) % 10;
        return true;
    }

    private boolean prepareReverseSudokuHand(Minecraft mc, int[] block) {
        int suitable = findSuitableReverseHotbarSlot(mc, block);
        if (suitable < 0 && tryClearHotbarForSudoku(mc)) return false;
        if (suitable >= 0 && suitable != mc.thePlayer.inventory.currentItem) {
            if (sudokuPreviousSlot < 0) sudokuPreviousSlot = mc.thePlayer.inventory.currentItem;
            sudokuAutomaticSlot = suitable;
            mc.thePlayer.inventory.currentItem = suitable;
            mc.playerController.updateController();
        }
        return true;
    }

    private static int findSuitableReverseHotbarSlot(Minecraft mc, int[] block) {
        for (int i = 0; i < 9; i++) {
            if (mc.thePlayer.inventory.getStackInSlot(i) == null) return i;
        }
        if (block == null || mc.theWorld == null) return -1;
        for (int i = 0; i < 9; i++) {
            net.minecraft.item.ItemStack stack = mc.thePlayer.inventory.getStackInSlot(i);
            if (stack != null && stack.getItem()
                .doesSneakBypassUse(mc.theWorld, block[0], block[1], block[2], mc.thePlayer)) return i;
        }
        return -1;
    }

    private boolean tryClearHotbarForSudoku(Minecraft mc) {
        int empty = -1;
        for (int i = 9; i < 36 && empty < 0; i++) {
            if (mc.thePlayer.inventory.getStackInSlot(i) == null) empty = i;
        }
        if (empty < 0) return false;
        for (int i = 0; i < 9; i++) {
            net.minecraft.item.ItemStack stack = mc.thePlayer.inventory.getStackInSlot(i);
            if (stack == null || stack.isItemStackDamageable()
                || stack.getItem() instanceof net.minecraft.item.ItemTool
                || stack.getItem() instanceof net.minecraft.item.ItemSword
                || stack.getItem() instanceof net.minecraft.item.ItemArmor
                || stack.getItem() instanceof net.minecraft.item.ItemFood
                || stack.getItem()
                    .getClass()
                    .getName()
                    .toLowerCase(java.util.Locale.ROOT)
                    .contains("backpack"))
                continue;
            if (sudokuPreviousSlot < 0) sudokuPreviousSlot = mc.thePlayer.inventory.currentItem;
            if (sudokuTransfer.clearHotbar(mc, i, empty)) {
                sudokuAutomaticSlot = i;
                activeAction = null;
                status = "Preparing an empty hand for Sudoku";
                return true;
            }
        }
        return false;
    }

    private void send(DetectedGame snapshot) {
        if (snapshot.type == MiniGame.MINESWEEPER
            && !MinesweeperActionGuard.valid(snapshot.minesweeper, activeAction)) {
            resetForNewRound();
            status = "Waiting for board update";
            return;
        }
        if (activeAction.type == SolverAction.Type.SET_VALUE && remainingClicksForActiveAction <= 0) {
            return;
        }
        if (snapshot.type == MiniGame.GAME_OF_LIGHT && bridge.isGameOfLightActionPending()) {
            if (System.currentTimeMillis() - lastActionAt >= LootGameSolverConfig.boardUpdateTimeoutMs) {
                cancel("Game of Light action timed out; solver stopped");
                return;
            }
            status = "Waiting: GoL";
            return;
        }
        if (interactionPending) {
            boolean sudokuProgress = activeAction.type == SolverAction.Type.SET_VALUE && sudokuValueBeforeClick >= 0
                && snapshot.sudokuPlayerValues != null
                && snapshot.sudokuPlayerValues[activeAction.position.y][activeAction.position.x]
                    != sudokuValueBeforeClick;
            ActionAckWatchdog.Decision decision = ActionAckWatchdog.decide(
                interactionPending,
                sudokuProgress,
                lastActionAt,
                System.currentTimeMillis(),
                LootGameSolverConfig.boardUpdateTimeoutMs);
            if (decision == ActionAckWatchdog.Decision.SEND) {
                // Advance a multi-click number cycle only after the visible digit changes.
                interactionPending = false;
                inventorySpaceNeeded = false;
            } else if (decision == ActionAckWatchdog.Decision.WAIT) {
                status = "Waiting: Board";
                return;
            } else {
                cancel("Action timed out; solver stopped");
                return;
            }
        }
        if (!bridge.isClearingFoliage() && !prepareEmptyHand(Minecraft.getMinecraft())) return;
        if (!bridge.interact(snapshot, activeAction, sudokuReverseClick)) {
            if (bridge.foliageClearingFailed()) {
                cancel("Could not clear foliage blocking the board");
                return;
            }
            String actionDesc = activeAction.type == SolverAction.Type.SET_VALUE
                ? "Setting Number " + activeAction.value
                : activeAction.type == SolverAction.Type.REVEAL ? "Revealing Tile"
                    : activeAction.type == SolverAction.Type.FLAG ? "Flagging Tile" : "Interacting";
            status = bridge.isClearingFoliage() ? "Clearing Foliage" : "Navigating to " + actionDesc;
            return;
        }
        bridge.recordSubmittedAction(snapshot);
        interactionPending = snapshot.type != MiniGame.GAME_OF_LIGHT;
        if (activeAction.type == SolverAction.Type.SET_VALUE) {
            sudokuValueBeforeClick = snapshot.sudokuPlayerValues[activeAction.position.y][activeAction.position.x];
        }
        lastActionAt = System.currentTimeMillis();
    }

    private boolean prepareEmptyHand(Minecraft mc) {
        if (mc == null || mc.thePlayer == null || mc.playerController == null) return false;
        if (mc.thePlayer.getHeldItem() == null) {
            inventorySpaceNeeded = false;
            return true;
        }
        int emptyHotbar = -1;
        for (int slot = 0; slot < 9 && emptyHotbar < 0; slot++) {
            if (mc.thePlayer.inventory.getStackInSlot(slot) == null) emptyHotbar = slot;
        }
        if (emptyHotbar >= 0) {
            if (sudokuPreviousSlot < 0) sudokuPreviousSlot = mc.thePlayer.inventory.currentItem;
            sudokuAutomaticSlot = emptyHotbar;
            mc.thePlayer.inventory.currentItem = emptyHotbar;
            mc.playerController.updateController();
            inventorySpaceNeeded = false;
            return true;
        }
        int empty = -1;
        for (int slot = 9; slot < 36; slot++) if (mc.thePlayer.inventory.getStackInSlot(slot) == null) {
            empty = slot;
            break;
        }
        if (empty >= 0) for (int slot = 0; slot < 9; slot++) {
            net.minecraft.item.ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slot);
            if (stack == null || InventoryProtection.essential(stack)
                || stack.hasTagCompound()
                || stack.hasDisplayName()) continue;
            if (sudokuPreviousSlot < 0) sudokuPreviousSlot = mc.thePlayer.inventory.currentItem;
            if (sudokuTransfer.clearHotbar(mc, slot, empty)) {
                sudokuAutomaticSlot = slot;
                inventorySpaceNeeded = false;
                status = "Preparing an empty hand for puzzle";
                return false;
            }
        }
        status = "Make an empty hotbar slot to solve the puzzle";
        inventorySpaceNeeded = true;
        return false;
    }

    public boolean isActionComplete(DetectedGame snapshot) {
        if (activeAction == null) return true;
        if (activeAction.type == SolverAction.Type.SET_VALUE) {
            return snapshot.sudokuPlayerValues != null
                && snapshot.sudokuPlayerValues[activeAction.position.y][activeAction.position.x] == activeAction.value;
        }
        return bridge.actionComplete(snapshot, activeAction);
    }

    public boolean requiresSneak() {
        return game == MiniGame.SUDOKU && activeAction != null
            && activeAction.type == SolverAction.Type.SET_VALUE
            && sudokuReverseClick;
    }

    public void cancel(String reason) {
        bridge.cancelFoliageClearing();
        bridge.releaseSneak();
        Minecraft mc = Minecraft.getMinecraft();
        sudokuTransfer.cancel(mc);
        if (mc.thePlayer != null && sudokuPreviousSlot >= 0
            && mc.thePlayer.inventory.currentItem == sudokuAutomaticSlot) {
            mc.thePlayer.inventory.currentItem = sudokuPreviousSlot;
            if (mc.playerController != null) mc.playerController.updateController();
        }
        sudokuPreviousSlot = -1;
        sudokuAutomaticSlot = -1;
        bridge.resetGameOfLightPendingAction();
        puzzleIdentity.clear();
        interactionPending = false;
        inventorySpaceNeeded = false;
        lastActionAt = 0L;
        mode = null;
        activeAction = null;
        activeActions = null;
        cachedRenderActions = null;
        lastSnapshotSignature = null;
        sudokuPuzzleSignature = null;
        sudokuValueBeforeClick = -1;
        queued = 0;
        remainingClicksForActiveAction = 0;
        sudokuReverseClick = false;
        for (int r = 0; r < 9; r++) {
            java.util.Arrays.fill(optimisticSudokuValues[r], 0);
        }
        status = reason;
    }

    public boolean isActive() {
        return mode != null;
    }

    public boolean inventoryTransferActive() {
        return sudokuTransfer.active();
    }

    public void pauseForScreen() {
        bridge.releaseSneak();
    }

    public String getStatus() {
        return status;
    }

    public MiniGame getGame() {
        return game;
    }

    public int getQueued() {
        return queued;
    }

    public DetectedGame getCurrentDetectedGame() {
        return currentSnapshot;
    }

    private List<SolverAction> computeActionsForGame(DetectedGame snapshot) {
        if (snapshot == null) return Collections.emptyList();
        if (snapshot.type == MiniGame.SUDOKU && snapshot.sudokuPlayerValues != null) {
            for (int r = 0; r < 9; r++) {
                for (int c = 0; c < 9; c++) {
                    int val = optimisticSudokuValues[r][c] != 0 ? optimisticSudokuValues[r][c]
                        : snapshot.sudokuPlayerValues[r][c];
                    if (snapshot.sudoku != null && val != 0) {
                        snapshot.sudoku.setPlayerValue(r, c, val);
                    }
                }
            }
        }
        SolveResult result = snapshot.type == MiniGame.MINESWEEPER ? minesweeperSolver.solve(snapshot.minesweeper)
            : snapshot.type == MiniGame.SUDOKU ? sudokuSolver.solve(snapshot.sudoku) : golSolver.solve(snapshot.gol);
        return planner.plan(
            result,
            ActionPlanner.Mode.SOLVE,
            LootGameSolverConfig.allowProbabilityMoves,
            LootGameSolverConfig.probabilityThreshold);
    }

    public List<SolverAction> getActiveActions() {
        if (currentSnapshot != null && currentSnapshot.type == MiniGame.GAME_OF_LIGHT) return cachedRenderActions;
        if (activeActions != null && !activeActions.isEmpty()) {
            return activeActions;
        }
        return cachedRenderActions;
    }

    public SolverAction getActiveAction() {
        return mode == null ? null : activeAction;
    }

    public int[] getBlockPos(CellPosition position) {
        DetectedGame cur = getCurrentDetectedGame();
        if (cur == null || cur.blockPositions == null) return null;
        return cur.blockPositions.get(position);
    }
}
