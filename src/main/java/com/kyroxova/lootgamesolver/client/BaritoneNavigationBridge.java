package com.kyroxova.lootgamesolver.client;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import net.minecraft.client.Minecraft;

import com.kyroxova.lootgamesolver.LootGameSolver;
import com.kyroxova.lootgamesolver.config.LootGameSolverConfig;

/** Owns one custom goal without cancelling a goal subsequently set by another caller. */
public final class BaritoneNavigationBridge {

    public static void disableChatCommands() {
        setInventoryHandling(false);
        try {
            Object settings = Class.forName("baritone.api.BaritoneAPI")
                .getMethod("getSettings")
                .invoke(null);
            Object setting = settings.getClass()
                .getField("embeddedChatDisabled")
                .get(settings);
            setting.getClass()
                .getField("value")
                .set(setting, true);
        } catch (ReflectiveOperationException | LinkageError failure) {
            com.kyroxova.lootgamesolver.LootGameSolver.LOG
                .warn("Could not disable embedded Baritone chat commands", failure);
        }
    }

    public enum Start {
        STARTED,
        ABSENT,
        BUSY,
        FAILED
    }

    public enum State {
        RUNNING,
        STOPPED,
        LOST
    }

    Object process;
    Object goal;
    Class<?> processApi;
    private Class<?> goalApi;
    Object pathing;
    Class<?> pathingApi;
    private Object inputHandler;
    private Class<?> inputHandlerApi;
    private Object clickLeft;
    private Object clickRight;
    private Object clickSprint;
    private Object cachedWorld;
    private Method isCachedMethod;
    private boolean inventoryHandlingForGoal;
    private Object previousSurfaceOnlySetting;
    private Object previousSurfaceOnlyValue;
    private boolean surfaceOnlyOverridden;

    public boolean isCached(int blockX, int blockZ) {
        try {
            if (isCachedMethod == null) {
                Class<?> api = Class.forName("baritone.api.BaritoneAPI");
                Object provider = api.getMethod("getProvider")
                    .invoke(null);
                if (provider == null) return false;
                Class<?> providerApi = Class.forName("baritone.api.IBaritoneProvider");
                Object baritone = providerApi.getMethod("getPrimaryBaritone")
                    .invoke(provider);
                if (baritone == null) return false;
                Class<?> baritoneApi = Class.forName("baritone.api.IBaritone");
                Object worldProvider = baritoneApi.getMethod("getWorldProvider")
                    .invoke(baritone);
                if (worldProvider == null) return false;
                Class<?> worldProviderApi = Class.forName("baritone.api.cache.IWorldProvider");
                Object currentWorld = worldProviderApi.getMethod("getCurrentWorld")
                    .invoke(worldProvider);
                if (currentWorld == null) return false;
                Class<?> worldDataApi = Class.forName("baritone.api.cache.IWorldData");
                cachedWorld = worldDataApi.getMethod("getCachedWorld")
                    .invoke(currentWorld);
                if (cachedWorld == null) return false;
                Class<?> cachedWorldApi = Class.forName("baritone.api.cache.ICachedWorld");
                isCachedMethod = cachedWorldApi.getMethod("isCached", int.class, int.class);
            }
            return (Boolean) isCachedMethod.invoke(cachedWorld, blockX, blockZ);
        } catch (Throwable failure) {
            cachedWorld = null;
            isCachedMethod = null;
            return false;
        }
    }

    public Start start(int x, int y, int z) {
        return start(x, y, z, 0, false);
    }

    public Start startWithoutBreaking(int x, int y, int z) {
        return start(x, y, z, 0, true);
    }

    public Start startPuzzleTileApproach(int x, int y, int z) {
        return start(x, y, z, 0, true, false, false);
    }

    public Start startWithPlacementWithoutBreaking(int x, int y, int z) {
        return start(x, y, z, 3, true);
    }

    public Start startAdjacent(int x, int y, int z) {
        return start(x, y, z, 1, false);
    }

    public Start startStructureApproach(int x, int y, int z) {
        return start(x, y, z, 4, false);
    }

    public Start startAdjacentWithoutBreaking(int x, int y, int z) {
        return start(x, y, z, 1, true, false, false);
    }

    public Start startHorizontal(int x, int z) {
        Minecraft mc = Minecraft.getMinecraft();
        boolean canSeeSky = mc != null && mc.theWorld != null
            && mc.thePlayer != null
            && com.kyroxova.lootgamesolver.explorer.pathfinder.BaritoneTransitCoordinator.isAtOpenSurface(
                mc.theWorld,
                (int) Math.floor(mc.thePlayer.posX),
                (int) Math.floor(mc.thePlayer.boundingBox.minY),
                (int) Math.floor(mc.thePlayer.posZ));
        return start(x, 0, z, 2, false, false, true, shouldUseSurfaceOnly(LootGameSolverConfig.caveMode, canSeeSky));
    }

    public static boolean shouldUseSurfaceOnly(boolean caveMode, boolean canSeeSky) {
        return !caveMode && canSeeSky;
    }

    public void disablePlacement() {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings")
                .invoke(null);
            Object allowPlace = settings.getClass()
                .getField("allowPlace")
                .get(settings);
            allowPlace.getClass()
                .getField("value")
                .set(allowPlace, false);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            LootGameSolver.LOG.debug("Could not disable Baritone block placement", ignored);
        }
    }

    private static void setInventoryHandling(boolean enabled) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings")
                .invoke(null);
            Object allowInventory = settings.getClass()
                .getField("allowInventory")
                .get(settings);
            allowInventory.getClass()
                .getField("value")
                .set(allowInventory, enabled);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            LootGameSolver.LOG.debug("Could not update Baritone inventory handling", ignored);
        }
    }

    private void restoreSurfaceOnly() {
        try {
            if (surfaceOnlyOverridden && previousSurfaceOnlySetting != null) previousSurfaceOnlySetting.getClass()
                .getField("value")
                .set(previousSurfaceOnlySetting, previousSurfaceOnlyValue);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            LootGameSolver.LOG.debug("Could not restore Baritone surfaceOnly setting", ignored);
        } finally {
            previousSurfaceOnlySetting = null;
            previousSurfaceOnlyValue = null;
            surfaceOnlyOverridden = false;
        }
    }

    private void discardSurfaceOnlySnapshot() {
        previousSurfaceOnlySetting = null;
        previousSurfaceOnlyValue = null;
        surfaceOnlyOverridden = false;
    }

    private Start start(int x, int y, int z, int kind, boolean forbidBreaking) {
        return start(x, y, z, kind, forbidBreaking, false, true, false);
    }

    private Start start(int x, int y, int z, int kind, boolean forbidBreaking, boolean preserveActiveGoal) {
        return start(x, y, z, kind, forbidBreaking, preserveActiveGoal, true, false);
    }

    private Start start(int x, int y, int z, int kind, boolean forbidBreaking, boolean preserveActiveGoal,
        boolean inventoryHandling) {
        return start(x, y, z, kind, forbidBreaking, preserveActiveGoal, inventoryHandling, false);
    }

    private Start start(int x, int y, int z, int kind, boolean forbidBreaking, boolean preserveActiveGoal,
        boolean inventoryHandling, boolean surfaceOnlyEnabled) {
        if (!ServerOptInGate.isAutomationAllowed(Minecraft.getMinecraft())) return Start.ABSENT;
        Class<?> api;
        try {
            api = Class.forName("baritone.api.BaritoneAPI");
        } catch (ClassNotFoundException absent) {
            return Start.ABSENT;
        } catch (LinkageError failure) {
            return Start.FAILED;
        }
        try {
            Object provider = api.getMethod("getProvider")
                .invoke(null);
            Class<?> providerApi = Class.forName("baritone.api.IBaritoneProvider");
            Object baritone = providerApi.getMethod("getPrimaryBaritone")
                .invoke(provider);
            Class<?> baritoneApi = Class.forName("baritone.api.IBaritone");
            Object candidatePathing = baritoneApi.getMethod("getPathingBehavior")
                .invoke(baritone);
            Object candidateInput = baritoneApi.getMethod("getInputOverrideHandler")
                .invoke(baritone);
            Class<?> candidateInputApi = Class.forName("baritone.api.utils.IInputOverrideHandler");
            Class<?> inputType = Class.forName("baritone.api.utils.input.Input");
            Object candidateClick = inputType.getField("CLICK_LEFT")
                .get(null);
            Object candidateRightClick = inputType.getField("CLICK_RIGHT")
                .get(null);
            Object candidateSprint = null;
            try {
                candidateSprint = inputType.getField("SPRINT")
                    .get(null);
            } catch (ReflectiveOperationException ignored) {
                LootGameSolver.LOG.debug("Baritone SPRINT input unavailable", ignored);
            }
            Class<?> candidatePathingApi = Class.forName("baritone.api.behavior.IPathingBehavior");
            Object manager = baritoneApi.getMethod("getPathingControlManager")
                .invoke(baritone);
            Class<?> managerApi = Class.forName("baritone.api.pathing.calc.IPathingControlManager");
            Optional<?> owner = (Optional<?>) managerApi.getMethod("mostRecentInControl")
                .invoke(manager);
            Object candidate = baritoneApi.getMethod("getCustomGoalProcess")
                .invoke(baritone);
            Class<?> baseProcessApi = Class.forName("baritone.api.process.IBaritoneProcess");
            if (owner.isPresent() && !Objects.equals(owner.get(), candidate)) return Start.BUSY;
            if ((Boolean) baseProcessApi.getMethod("isActive")
                .invoke(candidate)) {
                if (preserveActiveGoal) return Start.BUSY;
                try {
                    candidatePathingApi.getMethod("cancelEverything")
                        .invoke(candidatePathing);
                } catch (ReflectiveOperationException | LinkageError ignored) {
                    LootGameSolver.LOG.debug("Could not cancel active Baritone pathing", ignored);
                }
            }
            Class<?> customApi = Class.forName("baritone.api.process.ICustomGoalProcess");
            Class<?> goalType = Class.forName("baritone.api.pathing.goals.Goal");
            Object next = createNavigationGoal(x, y, z, kind);
            applyNavigationSettings(api, kind, forbidBreaking, surfaceOnlyEnabled);
            dispatchCustomGoal(customApi, goalType, candidate, next, x, y, z, kind, forbidBreaking);
            configurePathingOverrides(candidatePathingApi, candidatePathing);
            process = candidate;
            goal = next;
            processApi = customApi;
            goalApi = goalType;
            pathing = candidatePathing;
            pathingApi = candidatePathingApi;
            inputHandler = candidateInput;
            inputHandlerApi = candidateInputApi;
            clickLeft = candidateClick;
            clickRight = candidateRightClick;
            clickSprint = candidateSprint;
            inventoryHandlingForGoal = inventoryHandling;
            setInventoryHandling(inventoryHandlingForGoal);
            return Start.STARTED;
        } catch (ReflectiveOperationException | LinkageError failure) {
            return Start.FAILED;
        }
    }

    private static Object createNavigationGoal(int x, int y, int z, int kind) throws ReflectiveOperationException {
        if (kind == 1 || kind == 4) {
            Class<?> posType = Class.forName("baritone.api.utils.BetterBlockPos");
            Object pos = posType.getConstructor(int.class, int.class, int.class)
                .newInstance(x, y, z);
            return Class.forName("baritone.api.pathing.goals.GoalGetToBlock")
                .getConstructor(posType)
                .newInstance(pos);
        }
        if (kind == 2) {
            return Class.forName("baritone.api.pathing.goals.GoalXZ")
                .getConstructor(int.class, int.class)
                .newInstance(x, z);
        }
        return Class.forName("baritone.api.pathing.goals.GoalBlock")
            .getConstructor(int.class, int.class, int.class)
            .newInstance(x, y, z);
    }

    private void applyNavigationSettings(Class<?> api, int kind, boolean forbidBreaking, boolean surfaceOnlyEnabled) {
        try {
            Object settings = api.getMethod("getSettings")
                .invoke(null);
            Object surfaceOnlySetting = settings.getClass()
                .getField("surfaceOnly")
                .get(settings);
            java.lang.reflect.Field surfaceOnlyValue = surfaceOnlySetting.getClass()
                .getField("value");
            if (!surfaceOnlyOverridden) {
                previousSurfaceOnlySetting = surfaceOnlySetting;
                previousSurfaceOnlyValue = surfaceOnlyValue.get(surfaceOnlySetting);
                surfaceOnlyOverridden = true;
            }
            surfaceOnlyValue.set(surfaceOnlySetting, surfaceOnlyEnabled);
            Object allowPlace = settings.getClass()
                .getField("allowPlace")
                .get(settings);
            allowPlace.getClass()
                .getField("value")
                .set(allowPlace, !forbidBreaking || kind == 3);
            try {
                Object sprint = settings.getClass()
                    .getField("sprint")
                    .get(settings);
                sprint.getClass()
                    .getField("value")
                    .set(sprint, true);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                LootGameSolver.LOG.debug("Could not enable Baritone sprint setting", ignored);
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
            LootGameSolver.LOG.debug("Could not configure Baritone navigation settings", ignored);
        }
    }

    private static void dispatchCustomGoal(Class<?> customApi, Class<?> goalType, Object candidate, Object next, int x,
        int y, int z, int kind, boolean forbidBreaking) throws ReflectiveOperationException {
        if (kind == 4) {
            Class<?> posType = Class.forName("baritone.api.utils.BetterBlockPos");
            Object center = posType.getConstructor(int.class, int.class, int.class)
                .newInstance(x, y, z);
            customApi.getMethod("setGoalAndPathProtectingPuzzleFloor", goalType, posType)
                .invoke(candidate, next, center);
            return;
        }
        String methodName = kind == 3 ? "setGoalAndPathWithPlacementWithoutBreaking"
            : forbidBreaking ? "setGoalAndPathWithoutBreaking" : "setGoalAndPath";
        customApi.getMethod(methodName, goalType)
            .invoke(candidate, next);
    }

    private static void configurePathingOverrides(Class<?> candidatePathingApi, Object candidatePathing) {
        try {
            candidatePathingApi.getMethod("setNavigationChatOverride", Boolean.class)
                .invoke(candidatePathing, false);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            LootGameSolver.LOG.debug("Could not set Baritone navigation chat override", ignored);
        }
        try {
            candidatePathingApi.getMethod("setNavigationRenderOverride", Boolean.class, Boolean.class, Boolean.class)
                .invoke(candidatePathing, false, false, false);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            LootGameSolver.LOG.debug("Could not set Baritone navigation render override", ignored);
        }
    }

    public void renderOverlay(boolean visible) {
        if (pathing == null) return;
        try {
            pathingApi.getMethod("setNavigationRenderOverride", Boolean.class, Boolean.class, Boolean.class)
                .invoke(pathing, false, visible, false);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            LootGameSolver.LOG.debug("Could not update Baritone render overlay", ignored);
        }
    }

    public void setPaused(boolean paused) {
        if (paused) setInventoryHandling(false);
        if (process == null || processApi == null) {
            setInventoryHandling(false);
            return;
        }
        boolean owns = false;
        try {
            if (Objects.equals(
                processApi.getMethod("getGoal")
                    .invoke(process),
                goal)) {
                owns = true;
                processApi.getMethod("setPaused", boolean.class)
                    .invoke(process, paused);
                if (paused && inputHandler != null && inputHandlerApi != null) inputHandlerApi.getMethod("clearAllKeys")
                    .invoke(inputHandler);
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
            LootGameSolver.LOG.debug("Could not update Baritone pause state", ignored);
        }
        setInventoryHandling(!paused && owns && inventoryHandlingForGoal);
    }

    public boolean isPathing() {
        if (pathing == null || pathingApi == null) return false;
        try {
            return (Boolean) pathingApi.getMethod("isPathing")
                .invoke(pathing);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return true;
        }
    }

    public boolean isBreaking() {
        if (inputHandler == null || clickLeft == null) return false;
        try {
            try {
                Object executor = pathingApi.getMethod("getCurrent")
                    .invoke(pathing);
                if (executor != null && (Boolean) Class.forName("baritone.api.pathing.path.IPathExecutor")
                    .getMethod("isAimingForInteraction")
                    .invoke(executor)) return true;
            } catch (ReflectiveOperationException | LinkageError ignored) {
                LootGameSolver.LOG.debug("Could not query Baritone path executor interaction", ignored);
            }
            Method forced = inputHandlerApi.getMethod("isInputForcedDown", clickLeft.getClass());
            return (Boolean) forced.invoke(inputHandler, clickLeft)
                || (clickRight != null && (Boolean) forced.invoke(inputHandler, clickRight));
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return false;
        }
    }

    public boolean isMining() {
        if (inputHandler == null || inputHandlerApi == null || clickLeft == null) return false;
        try {
            Method forced = inputHandlerApi.getMethod("isInputForcedDown", clickLeft.getClass());
            return (Boolean) forced.invoke(inputHandler, clickLeft);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return false;
        }
    }

    public List<int[]> route() {
        List<int[]> result = new ArrayList<>();
        if (pathing == null) return result;
        try {
            Object executor = pathingApi.getMethod("getCurrent")
                .invoke(pathing);
            if (executor == null) return result;
            Class<?> executorApi = Class.forName("baritone.api.pathing.path.IPathExecutor");
            Object path = executorApi.getMethod("getPath")
                .invoke(executor);
            int index = (Integer) executorApi.getMethod("getPosition")
                .invoke(executor);
            List<?> positions = (List<?>) Class.forName("baritone.api.pathing.calc.IPath")
                .getMethod("positions")
                .invoke(path);
            Class<?> positionType = Class.forName("baritone.api.utils.BetterBlockPos");
            Method x = positionType.getMethod("getX"), y = positionType.getMethod("getY"),
                z = positionType.getMethod("getZ");
            for (int i = Math.max(0, index); i < positions.size() && result.size() < 96; i++) {
                Object pos = positions.get(i);
                result.add(new int[] { (Integer) x.invoke(pos), (Integer) y.invoke(pos), (Integer) z.invoke(pos) });
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
            result.clear();
        }
        return result;
    }

    public boolean completed() {
        if (process == null) return false;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer == null || goal == null || goalApi == null) return false;
            return completedAt(
                process,
                processApi,
                goal,
                goalApi,
                (int) Math.floor(mc.thePlayer.posX),
                (int) Math.floor(mc.thePlayer.boundingBox.minY),
                (int) Math.floor(mc.thePlayer.posZ));
        } catch (ReflectiveOperationException | LinkageError failure) {
            return false;
        }
    }

    public static boolean completedAt(Object process, Class<?> processApi, Object goal, Class<?> goalApi, int x, int y,
        int z) throws ReflectiveOperationException {
        return processApi.getMethod("getGoal")
            .invoke(process) == null && Objects.equals(
                processApi.getMethod("mostRecentGoal")
                    .invoke(process),
                goal)
            && (Boolean) goalApi.getMethod("isInGoal", int.class, int.class, int.class)
                .invoke(goal, x, y, z);
    }

    public State state() {
        if (process == null) return State.STOPPED;
        try {
            return Objects.equals(
                processApi.getMethod("getGoal")
                    .invoke(process),
                goal) ? State.RUNNING : State.LOST;
        } catch (ReflectiveOperationException | LinkageError failure) {
            return State.LOST;
        }
    }

    public void setSprinting(boolean sprint) {
        if (inputHandler != null && inputHandlerApi != null && clickSprint != null) {
            try {
                for (java.lang.reflect.Method m : inputHandlerApi.getMethods()) {
                    if ("setInputForceState".equals(m.getName()) && m.getParameterTypes().length == 2
                        && m.getParameterTypes()[1] == boolean.class) {
                        m.invoke(inputHandler, clickSprint, sprint);
                        break;
                    }
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {
                LootGameSolver.LOG.debug("Could not query Baritone path executor interaction", ignored);
            }
        }
    }

    public void stop() {
        boolean owns = false;
        if (process != null && processApi != null) {
            try {
                Object current = processApi.getMethod("getGoal")
                    .invoke(process);
                owns = (current == null || current == goal);
                if (owns) {
                    setInventoryHandling(false);
                    Class.forName("baritone.api.process.IBaritoneProcess")
                        .getMethod("onLostControl")
                        .invoke(process);
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {
                LootGameSolver.LOG.debug("Could not query Baritone path executor interaction", ignored);
            }
        }
        if (owns) {
            if (inputHandler != null && inputHandlerApi != null) {
                try {
                    if (clickSprint != null) {
                        for (java.lang.reflect.Method m : inputHandlerApi.getMethods()) {
                            if ("setInputForceState".equals(m.getName()) && m.getParameterTypes().length == 2
                                && m.getParameterTypes()[1] == boolean.class) {
                                m.invoke(inputHandler, clickSprint, false);
                                break;
                            }
                        }
                    }
                    inputHandlerApi.getMethod("clearAllKeys")
                        .invoke(inputHandler);
                } catch (ReflectiveOperationException | LinkageError ignored) {
                    LootGameSolver.LOG.debug("Could not query Baritone path executor interaction", ignored);
                }
            }
            if (pathing != null && pathingApi != null) {
                try {
                    pathingApi.getMethod("cancelEverything")
                        .invoke(pathing);
                } catch (ReflectiveOperationException | LinkageError ignored) {
                    LootGameSolver.LOG.debug("Could not query Baritone path executor interaction", ignored);
                }
                try {
                    pathingApi.getMethod("setNavigationRenderOverride", Boolean.class, Boolean.class, Boolean.class)
                        .invoke(pathing, false, false, false);
                } catch (ReflectiveOperationException | LinkageError ignored) {
                    LootGameSolver.LOG.debug("Could not query Baritone path executor interaction", ignored);
                }
                try {
                    pathingApi.getMethod("setNavigationChatOverride", Boolean.class)
                        .invoke(pathing, (Boolean) null);
                } catch (ReflectiveOperationException | LinkageError ignored) {
                    LootGameSolver.LOG.debug("Could not query Baritone path executor interaction", ignored);
                }
            }
            restoreSurfaceOnly();
        } else discardSurfaceOnlySnapshot();
        process = null;
        goal = null;
        processApi = null;
        goalApi = null;
        pathing = null;
        pathingApi = null;
        inputHandler = null;
        inputHandlerApi = null;
        clickLeft = null;
        clickRight = null;
        clickSprint = null;
    }

}
