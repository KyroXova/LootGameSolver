package com.kyroxova.lootgamesolver.client.puzzle;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;

import com.kyroxova.lootgamesolver.client.BaritoneNavigationBridge;
import com.kyroxova.lootgamesolver.explorer.trail.ExplorerTerrain;
import com.kyroxova.lootgamesolver.minecraft.LootGamesBridge;

/** Routes to a visible tile face without breaking or placing puzzle blocks. */
public final class PuzzleTileNavigator {

    private final BaritoneNavigationBridge navigation = new BaritoneNavigationBridge();
    private final List<int[]> tried = new ArrayList<int[]>();
    private int[] tile, goal;
    private int stalled, busyTicks;
    private double lastX, lastZ;
    private boolean directMoving;

    public boolean moving() {
        return directMoving || goal != null;
    }

    public void pause(boolean paused) {
        if (moving()) navigation.setPaused(paused);
    }

    public boolean tick(Minecraft mc, int[] target) {
        if (mc == null || mc.thePlayer == null
            || mc.theWorld == null
            || mc.playerController == null
            || target == null) {
            stop();
            return false;
        }
        double dx = target[0] + 0.5D - mc.thePlayer.posX;
        double dy = target[1] + 0.999D - mc.thePlayer.posY - mc.thePlayer.getEyeHeight();
        double dz = target[2] + 0.5D - mc.thePlayer.posZ;
        double distXZ = Math.hypot(dx, dz);
        double reach = Math.min(3.8D, mc.playerController.getBlockReachDistance() - 0.2D);
        boolean topVisible = LootGamesBridge.topFaceVisible(mc, target);
        if (isInteractableWithinReach(dx, dy, dz, reach, topVisible)) {
            stop();
            return true;
        }
        double floorY = target[1] + 1;
        if (Math.abs(mc.thePlayer.posY - floorY) < 1.4D && distXZ < 8.0D && topVisible) {
            moveDirectlyInRoom(mc, dx, dy, dz, distXZ);
            return true;
        }
        directMoving = false;
        boolean arrivedAtGoal = goal == null || navigation.state() != BaritoneNavigationBridge.State.RUNNING
            || atApproachGoal(mc.thePlayer.posX, mc.thePlayer.boundingBox.minY, mc.thePlayer.posZ, goal)
            || navigation.completed();
        boolean reachable = isInteractableWithinReach(dx, dy, dz, reach, topVisible) && arrivedAtGoal;
        updateTargetTile(mc, target, reach, reachable);
        if (reachable) {
            stopRoute();
            return true;
        }
        if (goal != null && tickActiveGoal(mc)) return true;
        return startNextCandidateRoute(mc, findReachableCandidates(mc, target, reach));
    }

    public static boolean isInteractableWithinReach(double dx, double dy, double dz, double reach,
        boolean topFaceVisible) {
        return topFaceVisible && withinReach(dx, dy, dz, reach);
    }

    private void moveDirectlyInRoom(Minecraft mc, double dx, double dy, double dz, double distXZ) {
        stopRoute();
        float targetYaw = com.kyroxova.lootgamesolver.client.AimHelper.calculateYaw(dx, dz);
        float targetPitch = com.kyroxova.lootgamesolver.client.AimHelper.calculatePitch(dx, dy, dz);
        mc.thePlayer.rotationYaw = com.kyroxova.lootgamesolver.client.AimHelper
            .stepRotation(mc.thePlayer.rotationYaw, targetYaw, 35.0F);
        mc.thePlayer.rotationPitch = com.kyroxova.lootgamesolver.client.AimHelper
            .stepRotation(mc.thePlayer.rotationPitch, targetPitch, 25.0F);
        if (distXZ <= 0.05D) {
            mc.thePlayer.motionX = 0.0D;
            mc.thePlayer.motionZ = 0.0D;
        } else {
            double speed = 0.30D;
            mc.thePlayer.motionX = (dx / distXZ) * speed;
            mc.thePlayer.motionZ = (dz / distXZ) * speed;
            mc.thePlayer.setSprinting(true);
            if (mc.thePlayer.isCollidedHorizontally && mc.thePlayer.onGround && hasHeadroom(mc)) mc.thePlayer.jump();
        }
        directMoving = true;
    }

    private void updateTargetTile(Minecraft mc, int[] target, double reach, boolean reachable) {
        if (java.util.Arrays.equals(tile, target)) return;
        if (!keepApproachForNewTile(
            mc,
            goal,
            target,
            reach,
            reachable,
            navigation.state() == BaritoneNavigationBridge.State.RUNNING)) stop();
        tile = target.clone();
        tried.clear();
    }

    private boolean tickActiveGoal(Minecraft mc) {
        double goalDx = goal[0] + 0.5D - mc.thePlayer.posX;
        double goalDz = goal[2] + 0.5D - mc.thePlayer.posZ;
        boolean sprint = goalDx * goalDx + goalDz * goalDz > 0.49D && mc.thePlayer.onGround
            && !mc.thePlayer.isSneaking()
            && mc.thePlayer.getFoodStats()
                .getFoodLevel() > 6;
        if (navigation.state() == BaritoneNavigationBridge.State.RUNNING) {
            navigation.setSprinting(sprint);
            if (sprint) {
                mc.thePlayer.setSprinting(true);
                if (mc.gameSettings != null && mc.gameSettings.keyBindSprint != null) {
                    net.minecraft.client.settings.KeyBinding
                        .setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), true);
                }
            }
        }
        double mx = mc.thePlayer.posX - lastX, mz = mc.thePlayer.posZ - lastZ;
        if (mx * mx + mz * mz >= 0.04D) {
            lastX = mc.thePlayer.posX;
            lastZ = mc.thePlayer.posZ;
            stalled = 0;
        } else stalled++;
        if (stalled >= 6 && stalled <= 18 && mc.thePlayer.onGround && hasHeadroom(mc)) mc.thePlayer.jump();
        if (navigation.state() == BaritoneNavigationBridge.State.RUNNING && stalled < 30) return true;
        tried.add(goal);
        stopRoute();
        return false;
    }

    private static boolean hasHeadroom(Minecraft mc) {
        return mc.theWorld != null && mc.thePlayer != null
            && com.kyroxova.lootgamesolver.explorer.trail.ExplorerTerrain.passable(
                mc.theWorld,
                (int) Math.floor(mc.thePlayer.posX),
                (int) Math.floor(mc.thePlayer.boundingBox.minY) + 2,
                (int) Math.floor(mc.thePlayer.posZ));
    }

    private List<int[]> findReachableCandidates(Minecraft mc, int[] target, double reach) {
        List<int[]> candidates = new ArrayList<int[]>();
        int y = target[1] + 1;
        for (int x = target[0] - 3; x <= target[0] + 3; x++) {
            for (int z = target[2] - 3; z <= target[2] + 3; z++) {
                int[] candidate = { x, y, z };
                if (isCandidateStandable(mc, target, candidate, reach)) candidates.add(candidate);
            }
        }
        candidates.sort((a, b) -> {
            double targetDistA = Math.hypot(a[0] + 0.5D - target[0] - 0.5D, a[2] + 0.5D - target[2] - 0.5D);
            double targetDistB = Math.hypot(b[0] + 0.5D - target[0] - 0.5D, b[2] + 0.5D - target[2] - 0.5D);
            double playerDistA = mc.thePlayer.getDistanceSq(a[0] + 0.5D, a[1], a[2] + 0.5D);
            double playerDistB = mc.thePlayer.getDistanceSq(b[0] + 0.5D, b[1], b[2] + 0.5D);
            return Double.compare(
                playerDistA + targetDistA * targetDistA * 2.0D,
                playerDistB + targetDistB * targetDistB * 2.0D);
        });
        return candidates;
    }

    private boolean isCandidateStandable(Minecraft mc, int[] target, int[] candidate, double reach) {
        if (sameFeetBlock(mc.thePlayer.posX, mc.thePlayer.boundingBox.minY, mc.thePlayer.posZ, candidate)) return false;
        for (int[] old : tried) if (java.util.Arrays.equals(old, candidate)) return false;
        if (!ExplorerTerrain.puzzleCenterStandable(mc.theWorld, candidate[0], candidate[1], candidate[2])
            || !ExplorerTerrain.safe(mc.theWorld, candidate[0], candidate[1], candidate[2])) return false;
        double cx = candidate[0] + 0.5D - target[0] - 0.5D;
        double cz = candidate[2] + 0.5D - target[2] - 0.5D;
        return Math.hypot(cx, cz) >= 0.8D && withinReach(cx, mc.thePlayer.getEyeHeight() + 0.001D, cz, reach)
            && LootGamesBridge.topFaceVisibleFrom(
                mc,
                target,
                candidate[0] + 0.5D,
                candidate[1] + mc.thePlayer.getEyeHeight(),
                candidate[2] + 0.5D);
    }

    private boolean startNextCandidateRoute(Minecraft mc, List<int[]> candidates) {
        for (int[] candidate : candidates) {
            BaritoneNavigationBridge.Start result = navigation
                .startPuzzleTileApproach(candidate[0], candidate[1], candidate[2]);
            if (result == BaritoneNavigationBridge.Start.STARTED) {
                goal = candidate;
                stalled = 0;
                busyTicks = 0;
                lastX = mc.thePlayer.posX;
                lastZ = mc.thePlayer.posZ;
                return true;
            }
            if (result == BaritoneNavigationBridge.Start.BUSY) return ++busyTicks < 20;
            tried.add(candidate);
        }
        return false;
    }

    private void stopRoute() {
        if (goal != null) navigation.stop();
        goal = null;
        stalled = 0;
    }

    public static boolean withinReach(double dx, double dy, double dz, double reach) {
        return reach > 0 && dx * dx + dy * dy + dz * dz <= reach * reach;
    }

    public static boolean keepApproachForNewTile(boolean reachable, boolean hasGoal, boolean running) {
        return reachable && hasGoal && running;
    }

    public static boolean keepApproachForNewTile(Minecraft mc, int[] goal, int[] newTarget, double reach,
        boolean reachable, boolean running) {
        if (!running || goal == null || newTarget == null) return false;
        if (reachable) return true;
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) return false;
        double eyeHeight = mc.thePlayer.getEyeHeight();
        double cx = goal[0] + 0.5D - newTarget[0] - 0.5D;
        double cz = goal[2] + 0.5D - newTarget[2] - 0.5D;
        double cy = eyeHeight + 0.001D;
        if (!withinReach(cx, cy, cz, reach)) return false;
        return LootGamesBridge.topFaceVisibleFrom(mc, newTarget, goal[0] + 0.5D, goal[1] + eyeHeight, goal[2] + 0.5D);
    }

    public static boolean sameFeetBlock(double x, double y, double z, int[] pos) {
        return (int) Math.floor(x) == pos[0] && (int) Math.floor(y) == pos[1] && (int) Math.floor(z) == pos[2];
    }

    public static boolean atApproachGoal(double x, double y, double z, int[] pos) {
        double dx = x - pos[0] - 0.5D, dz = z - pos[2] - 0.5D;
        return Math.floor(y) == pos[1] && dx * dx + dz * dz <= 0.55D * 0.55D;
    }

    public void stop() {
        stopRoute();
        directMoving = false;
        tile = null;
        tried.clear();
        busyTicks = 0;
    }
}
