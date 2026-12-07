package com.kyroxova.lootgamesolver.explorer.pathfinder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.world.World;

import com.kyroxova.lootgamesolver.client.BaritoneNavigationBridge;
import com.kyroxova.lootgamesolver.config.LootGameSolverConfig;
import com.kyroxova.lootgamesolver.explorer.Explorer;
import com.kyroxova.lootgamesolver.explorer.trail.ExplorerTerrain;

public final class BaritoneTransitCoordinator {

    public boolean centerMove;
    public boolean structureMove;
    public boolean preRouting;
    public boolean searchMove;
    public boolean searchHandoff;
    public boolean searchNext;
    public boolean returnMove;
    public boolean returnWaiting;
    public boolean resumeSearch;
    public boolean surfaceMove;
    public boolean shoreMove;
    private int[] shoreGoal;
    private int shoreArrivalWait;
    private boolean surfaceWaiting;
    private boolean surfaceSolved;
    private int surfaceWait;
    private int surfaceStallTicks;
    private double surfaceLastX, surfaceLastY, surfaceLastZ;
    private int structureStallTicks;
    private double structureLastX, structureLastY, structureLastZ;
    private boolean structureWaiting;
    private int structureWait;
    private int searchStallTicks;
    private double searchLastX, searchLastY, searchLastZ;
    private int preRouteFailures;
    private int surfaceExitAttempts;
    private int[] surfaceGoal;
    private net.minecraft.tileentity.TileEntity surfaceResumeTarget;
    public boolean returnSolved;
    public int returnWait;
    public int[] returnPoint;
    public World returnWorld;
    public int searchX, searchZ;
    public int searchTicks;
    public int handoffTicks;
    private int routeFailures;
    private int rewardViewStalled;
    private double rewardViewX, rewardViewZ;
    public boolean breaking;
    public final List<int[]> routePreview = new ArrayList<int[]>();
    public int previewTick;

    public void reset() {
        centerMove = false;
        rewardViewStalled = 0;
        structureMove = false;
        preRouting = false;
        searchMove = false;
        searchHandoff = false;
        searchNext = false;
        returnMove = false;
        returnWaiting = false;
        resumeSearch = false;
        surfaceMove = false;
        shoreMove = false;
        shoreGoal = null;
        shoreArrivalWait = 0;
        surfaceWaiting = false;
        surfaceWait = 0;
        surfaceStallTicks = 0;
        structureStallTicks = 0;
        structureWaiting = false;
        structureWait = 0;
        searchStallTicks = 0;
        preRouteFailures = 0;
        surfaceExitAttempts = 0;
        surfaceGoal = null;
        surfaceResumeTarget = null;
        returnSolved = false;
        returnWait = 0;
        returnPoint = null;
        returnWorld = null;
        searchX = 0;
        searchZ = 0;
        searchTicks = 0;
        handoffTicks = 0;
        routeFailures = 0;
        breaking = false;
        routePreview.clear();
        previewTick = 0;
    }

    public boolean active() {
        return centerMove || structureMove
            || searchMove
            || returnMove
            || returnWaiting
            || resumeSearch
            || surfaceMove
            || shoreMove;
    }

    public static boolean needsSurfaceExit(boolean insideRoom, boolean canSeeSky) {
        return insideRoom || !canSeeSky;
    }

    public boolean beginSurfaceExit(Minecraft mc, Explorer explorer) {
        return beginSurfaceExit(mc, explorer, true);
    }

    public boolean beginSurfaceExit(Minecraft mc, Explorer explorer, boolean solved) {
        surfaceGoal = findSurfaceGoal(mc, 0);
        if (surfaceGoal == null) return false;
        surfaceSolved = solved;
        surfaceMove = true;
        surfaceWaiting = true;
        surfaceWait = 0;
        surfaceStallTicks = 0;
        surfaceLastX = mc.thePlayer.posX;
        surfaceLastY = mc.thePlayer.posY;
        surfaceLastZ = mc.thePlayer.posZ;
        routeFailures = 0;
        explorer.walking = true;
        explorer.searching = false;
        explorer.status = "Finding a safe route to the surface";
        return true;
    }

    public boolean beginSurfaceExitForTarget(Minecraft mc, Explorer explorer) {
        if (!canRetrySurfaceExitForTarget(surfaceExitAttempts)) return false;
        net.minecraft.tileentity.TileEntity savedTarget = explorer == null ? null : explorer.target;
        if (!beginSurfaceExit(mc, explorer, false)) return false;
        surfaceExitAttempts++;
        surfaceResumeTarget = savedTarget;
        return true;
    }

    public static boolean canRetrySurfaceExitForTarget(int attempts) {
        return attempts < 2;
    }

    public static boolean isAtOpenSurface(World world, int x, int y, int z) {
        if (world == null || !world.blockExists(x, y, z) || !world.canBlockSeeTheSky(x, y, z)) return false;
        int height = world.getHeightValue(x, z);
        if (y < height - 1) return false;
        int openNeighbors = 0;
        int[][] offsets = { { 2, 0 }, { -2, 0 }, { 0, 2 }, { 0, -2 } };
        for (int[] off : offsets) {
            int nx = x + off[0], nz = z + off[1];
            if (!world.blockExists(nx, y, nz)) continue;
            if (world.canBlockSeeTheSky(nx, y + 2, nz) && world.getHeightValue(nx, nz) <= y + 2) openNeighbors++;
        }
        return hasEnoughOpenSurfaceNeighbors(openNeighbors);
    }

    public static boolean hasEnoughOpenSurfaceNeighbors(int openNeighbors) {
        return openNeighbors >= 2;
    }

    private static int[] findSurfaceGoal(Minecraft mc, int skip) {
        int px = (int) Math.floor(mc.thePlayer.posX);
        int py = (int) Math.floor(mc.thePlayer.boundingBox.minY);
        int pz = (int) Math.floor(mc.thePlayer.posZ);
        int[] found = null;
        for (int radius = 8; radius <= 36 && found == null; radius += 4) {
            for (int dx = -radius; dx <= radius && found == null; dx += 4) {
                for (int dz = -radius; dz <= radius && found == null; dz += 4) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = px + dx, z = pz + dz;
                    if (!mc.theWorld.blockExists(x, 64, z)) continue;
                    int y = mc.theWorld.getHeightValue(x, z);
                    if (y <= 0 || y >= 254
                        || Math.max(Math.abs(dx), Math.abs(dz)) < Math.min(16, Math.max(6, (y - py) / 2))
                        || !isAtOpenSurface(mc.theWorld, x, y, z)
                        || !ExplorerTerrain.solidCheckpoint(mc.theWorld, x, y, z)) continue;
                    if (skip-- <= 0) found = new int[] { x, y, z };
                }
            }
        }
        return found;
    }

    public void rememberReturnPoint(Minecraft mc) {
        returnPoint = null;
        returnWorld = null;
    }

    public void beginShoreMove(int[] goal) {
        shoreGoal = goal.clone();
        shoreArrivalWait = 0;
        shoreMove = true;
    }

    public void beginPendingStructureHandoff(boolean usePreRouting) {
        structureMove = true;
        preRouting = usePreRouting;
        structureWaiting = true;
        structureWait = 0;
        structureStallTicks = 0;
    }

    public boolean tick(Minecraft mc, Explorer explorer) {
        breaking = active() && explorer.baritoneNavigation.isBreaking();
        updateBaritoneOverlayAndSprint(mc, explorer);
        if (shoreMove) return tickShoreMove(mc, explorer);
        if (surfaceMove) return tickSurfaceMove(mc, explorer);
        if (returnWaiting || returnMove || resumeSearch) return tickReturnMove(mc, explorer);
        if (searchMove) return tickSearchMove(mc, explorer);
        if (structureMove) return tickStructureMove(mc, explorer);
        if (centerMove) return tickCenterMove(mc, explorer);
        return false;
    }

    private void updateBaritoneOverlayAndSprint(Minecraft mc, Explorer explorer) {
        if (active() && explorer.baritoneNavigation.state() == BaritoneNavigationBridge.State.RUNNING) {
            explorer.baritoneNavigation.renderOverlay(LootGameSolverConfig.showOverlay);
            if (mc.thePlayer != null) {
                boolean wantSprint = !mc.thePlayer.isInWater() && !mc.thePlayer.isSneaking()
                    && mc.thePlayer.getFoodStats()
                        .getFoodLevel() > 6;
                explorer.baritoneNavigation.setSprinting(wantSprint);
                if (wantSprint) {
                    mc.thePlayer.setSprinting(true);
                    if (mc.gameSettings != null && mc.gameSettings.keyBindSprint != null) {
                        net.minecraft.client.settings.KeyBinding
                            .setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), true);
                    }
                }
            }
            if (routePreview.isEmpty() || ++previewTick % 2 == 0) {
                routePreview.clear();
                routePreview.addAll(explorer.baritoneNavigation.route());
            }
            if (shoreMove) explorer.status = "Swimming to a dry entrance";
            else if (surfaceMove || returnMove) explorer.status = "Ascending to Surface";
            else if (structureMove) explorer.status = preRouting ? "Pre-routing to Puzzle" : "Walking to LootGame";
            else if (centerMove) explorer.status = "Moving to board center";
            else if (searchMove) explorer.status = "Exploring for structures";
        } else if (!routePreview.isEmpty()) {
            routePreview.clear();
            explorer.baritoneNavigation.setSprinting(false);
            if (mc.gameSettings != null && mc.gameSettings.keyBindSprint != null) {
                net.minecraft.client.settings.KeyBinding
                    .setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), false);
            }
        }
    }

    private boolean tickShoreMove(Minecraft mc, Explorer explorer) {
        if (mc.thePlayer == null || mc.theWorld == null || explorer.world != mc.theWorld || shoreGoal == null) {
            explorer.baritoneNavigation.stop();
            shoreMove = false;
            explorer.walking = false;
            return true;
        }
        int x = (int) Math.floor(mc.thePlayer.posX);
        int y = (int) Math.floor(mc.thePlayer.boundingBox.minY);
        int z = (int) Math.floor(mc.thePlayer.posZ);
        boolean near = nearShoreGoal(x, y, z, shoreGoal);
        if (near && mc.thePlayer.onGround
            && !mc.thePlayer.isInWater()
            && ExplorerTerrain.dryShore(mc.theWorld, x, y, z)
            && ExplorerTerrain.safe(mc.theWorld, x, y, z)) {
            explorer.baritoneNavigation.stop();
            shoreMove = false;
            shoreGoal = null;
            if (explorer.excavationPlanner.beginDiggingAtCurrentPosition(mc, explorer)) {
                explorer.walking = true;
                explorer.searching = false;
                return false;
            }
            explorer.stop(mc, "Unable to start excavation from the dry entrance");
            return true;
        }
        if (explorer.baritoneNavigation.state() == BaritoneNavigationBridge.State.RUNNING) return true;
        if (near && !mc.thePlayer.onGround && ++shoreArrivalWait <= 20) return true;
        explorer.baritoneNavigation.stop();
        shoreMove = false;
        shoreGoal = null;
        if (!explorer.findDryEntrance(mc)) {
            explorer.stop(mc, "No safe route to a dry entrance");
            return true;
        }
        return shoreMove;
    }

    private boolean tickSurfaceMove(Minecraft mc, Explorer explorer) {
        if (mc.thePlayer == null || mc.theWorld == null || explorer.world != mc.theWorld) {
            explorer.baritoneNavigation.stop();
            reset();
            explorer.walking = false;
            return false;
        }
        int x = (int) Math.floor(mc.thePlayer.posX), y = (int) Math.floor(mc.thePlayer.boundingBox.minY);
        int z = (int) Math.floor(mc.thePlayer.posZ);
        if (!explorer.insideDungeonRoom(mc) && isAtOpenSurface(mc.theWorld, x, y, z)) {
            explorer.baritoneNavigation.stop();
            surfaceMove = false;
            resumeSearch = true;
            returnWorld = mc.theWorld;
            returnSolved = surfaceSolved;
            returnWait = 0;
            explorer.status = "On the surface; preparing the next search";
            return true;
        }
        if (surfaceWaiting) {
            BaritoneNavigationBridge.Start started = explorer.baritoneNavigation
                .start(surfaceGoal[0], surfaceGoal[1], surfaceGoal[2]);
            if (started == BaritoneNavigationBridge.Start.STARTED) surfaceWaiting = false;
            else if (started != BaritoneNavigationBridge.Start.BUSY || ++surfaceWait > 40)
                replanSurfaceGoal(mc, explorer);
            return true;
        }
        double dx = mc.thePlayer.posX - surfaceLastX;
        double dy = mc.thePlayer.posY - surfaceLastY;
        double dz = mc.thePlayer.posZ - surfaceLastZ;
        if (dx * dx + dy * dy + dz * dz >= 0.25D) {
            surfaceLastX = mc.thePlayer.posX;
            surfaceLastY = mc.thePlayer.posY;
            surfaceLastZ = mc.thePlayer.posZ;
            surfaceStallTicks = 0;
        } else surfaceStallTicks = surfaceIdleTicks(surfaceStallTicks, explorer.baritoneNavigation.isMining());
        if (explorer.baritoneNavigation.state() == BaritoneNavigationBridge.State.RUNNING && surfaceStallTicks < 160)
            return true;
        explorer.baritoneNavigation.stop();
        surfaceStallTicks = 0;
        surfaceGoal = findSurfaceGoal(mc, ++routeFailures);
        if (surfaceGoal == null || routeFailures >= 3) {
            surfaceMove = false;
            if ((!explorer.insideDungeonRoom(mc) && LootGameSolverConfig.staircaseEnabled
                && explorer.beginDiggingToSurface(mc))
                || (explorer.insideDungeonRoom(mc) && explorer.startRoomExitSearch(mc))
                || explorer.startSavedReturn(mc, true, 128)
                || (LootGameSolverConfig.staircaseEnabled && explorer.beginDiggingToSurface(mc))) return true;
            explorer.stop(mc, "No safe surface route found");
        } else {
            surfaceWaiting = true;
            surfaceWait = 0;
            explorer.status = "Replanning the surface route";
        }
        return true;
    }

    private void replanSurfaceGoal(Minecraft mc, Explorer explorer) {
        surfaceWait = 0;
        surfaceGoal = findSurfaceGoal(mc, ++routeFailures);
        if (surfaceGoal == null) {
            routeFailures = 0;
            surfaceGoal = findSurfaceGoal(mc, 0);
        }
        if (surfaceGoal == null) {
            surfaceMove = false;
            explorer.stop(mc, "No safe surface destination found");
        } else explorer.status = "Replanning the surface route";
    }

    private boolean tickReturnMove(Minecraft mc, Explorer explorer) {
        if (mc.thePlayer == null || mc.theWorld == null || returnWorld != mc.theWorld) {
            explorer.baritoneNavigation.stop();
            reset();
            explorer.walking = false;
            explorer.returning = false;
            return false;
        }
        if (resumeSearch) {
            if (++returnWait >= 3) {
                resumeSearch = false;
                returnPoint = null;
                returnWorld = null;
                if (surfaceResumeTarget != null) {
                    explorer.target = surfaceResumeTarget;
                    surfaceResumeTarget = null;
                    explorer.routeToStructure(mc);
                } else {
                    explorer.continueProgressiveSearch(mc, returnSolved);
                }
            }
            return true;
        }
        if (returnWaiting) {
            BaritoneNavigationBridge.Start started = explorer.baritoneNavigation
                .start(returnPoint[0], returnPoint[1], returnPoint[2]);
            if (started == BaritoneNavigationBridge.Start.STARTED) {
                returnWaiting = false;
                returnMove = true;
            } else if (started != BaritoneNavigationBridge.Start.BUSY || ++returnWait > 40) {
                returnWaiting = false;
                resumeSearch = true;
                returnWait = 0;
                explorer.status = "Continuing exploration";
            }
            return true;
        }
        double distToExit = returnPoint == null ? 0D
            : Math.hypot(mc.thePlayer.posX - returnPoint[0] - 0.5D, mc.thePlayer.posZ - returnPoint[2] - 0.5D);
        boolean onSurface = mc.theWorld.canBlockSeeTheSky(
            (int) Math.floor(mc.thePlayer.posX),
            (int) Math.floor(mc.thePlayer.boundingBox.minY),
            (int) Math.floor(mc.thePlayer.posZ));
        boolean arrived = onSurface
            || (mc.thePlayer.onGround && distToExit <= 2.5D
                && Math.abs(mc.thePlayer.boundingBox.minY - returnPoint[1]) <= 2)
            || (explorer.baritoneNavigation.completed() && distToExit <= 4.0D);
        if (arrived) {
            explorer.baritoneNavigation.stop();
            returnMove = false;
            resumeSearch = true;
            returnWait = 0;
            explorer.walking = false;
            explorer.returning = false;
            explorer.entrySurfacePoint = null;
        } else if (explorer.baritoneNavigation.state() != BaritoneNavigationBridge.State.RUNNING) {
            returnMove = false;
            resumeSearch = true;
            returnWait = 0;
            explorer.status = "Continuing exploration";
        }
        return true;
    }

    private boolean tickSearchMove(Minecraft mc, Explorer explorer) {
        if (explorer.world != mc.theWorld || mc.thePlayer == null || mc.theWorld == null) {
            explorer.baritoneNavigation.stop();
            searchMove = false;
            explorer.walking = false;
            return false;
        }
        if (Math.hypot(mc.thePlayer.posX - searchX - 0.5D, mc.thePlayer.posZ - searchZ - 0.5D) > 512D) {
            explorer.baritoneNavigation.stop();
            reset();
            explorer.continueProgressiveSearch(mc, false);
            return true;
        }
        double aimDx = (searchX + 0.5D) - mc.thePlayer.posX;
        double aimDz = (searchZ + 0.5D) - mc.thePlayer.posZ;
        if (!explorer.baritoneNavigation.isMining() && !explorer.baritoneNavigation.isBreaking()
            && explorer.baritoneNavigation.state() != BaritoneNavigationBridge.State.RUNNING) {
            explorer.look((float) (Math.atan2(aimDz, aimDx) * 180D / Math.PI) - 90F, 0F);
        }
        if (!searchHandoff && ++searchTicks % 10 == 0) {
            explorer.scan(mc);
            if (explorer.target != null) {
                explorer.baritoneNavigation.stop();
                searchMove = false;
                searchHandoff = false;
                rememberReturnPoint(mc);
                explorer.routeToStructure(mc);
                return true;
            }
        }
        if (searchHandoff) {
            searchStallTicks = 0;
            advanceSearchHandoff(mc, explorer);
        } else if (explorer.baritoneNavigation.state() != BaritoneNavigationBridge.State.RUNNING) {
            searchStallTicks = 0;
            advanceStoppedSearchMove(mc, explorer);
        } else {
            double sdx = mc.thePlayer.posX - searchLastX;
            double sdy = mc.thePlayer.posY - searchLastY;
            double sdz = mc.thePlayer.posZ - searchLastZ;
            if (sdx * sdx + sdy * sdy + sdz * sdz >= 0.25D) {
                searchLastX = mc.thePlayer.posX;
                searchLastY = mc.thePlayer.posY;
                searchLastZ = mc.thePlayer.posZ;
                searchStallTicks = 0;
            } else {
                searchStallTicks = surfaceIdleTicks(
                    searchStallTicks,
                    explorer.baritoneNavigation.isMining() || explorer.baritoneNavigation.isBreaking());
            }
            if (searchStallTicks >= 160) {
                explorer.baritoneNavigation.stop();
                searchStallTicks = 0;
                int px = (int) Math.floor(mc.thePlayer.posX);
                int py = (int) Math.floor(mc.thePlayer.boundingBox.minY);
                int pz = (int) Math.floor(mc.thePlayer.posZ);
                if (!LootGameSolverConfig.caveMode && !mc.theWorld.canBlockSeeTheSky(px, py, pz)
                    && beginSurfaceExit(mc, explorer, false)) {
                    searchMove = false;
                    return true;
                }
                explorer.rotateSearch(mc);
                queueNextSearchLeg(explorer);
                explorer.status = "Search stalled; picking a new direction";
            }
        }
        return true;
    }

    private void advanceSearchHandoff(Minecraft mc, Explorer explorer) {
        BaritoneNavigationBridge.Start started = searchNext
            ? explorer.baritoneNavigation.startHorizontal(searchX, searchZ)
            : explorer.baritoneNavigation
                .startStructureApproach(explorer.target.xCoord, explorer.target.yCoord, explorer.target.zCoord);
        if (started == BaritoneNavigationBridge.Start.STARTED) {
            searchHandoff = false;
            if (searchNext) {
                searchNext = false;
                explorer.status = "Exploring for structures";
            } else {
                searchMove = false;
                rememberReturnPoint(mc);
                structureMove = true;
                explorer.searching = false;
                explorer.status = "Walking to LootGame";
            }
        } else if (started != BaritoneNavigationBridge.Start.BUSY || ++handoffTicks > 40) {
            searchHandoff = false;
            explorer.rotateSearch(mc);
            queueNextSearchLeg(explorer);
            explorer.status = "Replanning search";
        }
    }

    private void advanceStoppedSearchMove(Minecraft mc, Explorer explorer) {
        double distToGoal = Math.hypot(mc.thePlayer.posX - searchX - 0.5D, mc.thePlayer.posZ - searchZ - 0.5D);
        boolean arrived = (explorer.baritoneNavigation.completed() && distToGoal <= 4.0D) || distToGoal <= 2.5D;
        explorer.baritoneNavigation.stop();
        if (arrived) {
            explorer.scan(mc);
            if (explorer.target != null) {
                searchMove = false;
                searchHandoff = false;
                rememberReturnPoint(mc);
                explorer.routeToStructure(mc);
                return;
            }
            int[] next = explorer.search == null ? null : explorer.search.next();
            if (next == null) {
                explorer.rotateSearch(mc);
                next = explorer.search == null ? null : explorer.search.next();
            }
            if (next != null) {
                searchX = next[0];
                searchZ = next[1];
                searchNext = true;
                searchHandoff = true;
                handoffTicks = 0;
                routeFailures = 0;
            }
        } else if (distToGoal > 4.0D && ++routeFailures <= 12) {
            searchNext = true;
            searchHandoff = true;
            handoffTicks = 0;
            explorer.status = "Exploring for structures";
        } else {
            routeFailures = 0;
            explorer.rotateSearch(mc);
            queueNextSearchLeg(explorer);
        }
    }

    private void queueNextSearchLeg(Explorer explorer) {
        int[] next = explorer.search == null ? null : explorer.search.next();
        if (next == null) return;
        searchX = next[0];
        searchZ = next[1];
        searchNext = true;
        searchHandoff = true;
        handoffTicks = 0;
    }

    private boolean tickStructureMove(Minecraft mc, Explorer explorer) {
        if (explorer.world != mc.theWorld || mc.thePlayer == null || mc.theWorld == null) {
            explorer.baritoneNavigation.stop();
            structureMove = false;
            preRouting = false;
            explorer.walking = false;
            return false;
        }
        if (explorer.target != null && explorer.reachableBoard(mc)) {
            int[] arrivedAt = { explorer.target.xCoord, explorer.target.yCoord, explorer.target.zCoord };
            explorer.baritoneNavigation.stop();
            structureMove = false;
            preRouting = false;
            structureWaiting = false;
            structureWait = 0;
            structureStallTicks = 0;
            preRouteFailures = 0;
            explorer.stop(mc, "Arrived at LootGame; opening puzzle");
            explorer.knownStructure = arrivedAt;
            explorer.puzzleArrivalPending = true;
        } else if (structureWaiting && explorer.target != null) {
            BaritoneNavigationBridge.Start retry = preRouting
                ? explorer.baritoneNavigation.startHorizontal(explorer.target.xCoord, explorer.target.zCoord)
                : explorer.baritoneNavigation
                    .startStructureApproach(explorer.target.xCoord, explorer.target.yCoord, explorer.target.zCoord);
            if (retry == BaritoneNavigationBridge.Start.STARTED) {
                structureWaiting = false;
                structureWait = 0;
            } else if (retry != BaritoneNavigationBridge.Start.BUSY || ++structureWait > 40) {
                structureWaiting = false;
                structureWait = 0;
                recoverStalledStructureMove(mc, explorer);
            }
        } else if (preRouting && explorer.target != null) {
            advanceStructurePreRouting(mc, explorer);
            if (structureMove && checkStructureStall(mc, explorer)) recoverStalledStructureMove(mc, explorer);
        } else if (explorer.baritoneNavigation.state() != BaritoneNavigationBridge.State.RUNNING) {
            recoverStalledStructureMove(mc, explorer);
        } else if (checkStructureStall(mc, explorer)) {
            recoverStalledStructureMove(mc, explorer);
        }
        return true;
    }

    private boolean checkStructureStall(Minecraft mc, Explorer explorer) {
        double dx = mc.thePlayer.posX - structureLastX;
        double dy = mc.thePlayer.posY - structureLastY;
        double dz = mc.thePlayer.posZ - structureLastZ;
        if (dx * dx + dy * dy + dz * dz >= 0.25D) {
            structureLastX = mc.thePlayer.posX;
            structureLastY = mc.thePlayer.posY;
            structureLastZ = mc.thePlayer.posZ;
            structureStallTicks = 0;
            return false;
        }
        structureStallTicks = surfaceIdleTicks(
            structureStallTicks,
            explorer.baritoneNavigation.isMining() || explorer.baritoneNavigation.isBreaking());
        return structureStallTicks >= 160;
    }

    private void recoverStalledStructureMove(Minecraft mc, Explorer explorer) {
        explorer.baritoneNavigation.stop();
        structureMove = false;
        preRouting = false;
        structureStallTicks = 0;
        preRouteFailures = 0;
        if (explorer.target != null && ++routeFailures <= 3) {
            if (explorer.insideDungeonRoom(mc) && explorer.startRoomExitSearch(mc)) return;
            int px = (int) Math.floor(mc.thePlayer.posX);
            int py = (int) Math.floor(mc.thePlayer.boundingBox.minY);
            int pz = (int) Math.floor(mc.thePlayer.posZ);
            double hDist = Math.hypot(
                mc.thePlayer.posX - explorer.target.xCoord - 0.5D,
                mc.thePlayer.posZ - explorer.target.zCoord - 0.5D);
            if (!LootGameSolverConfig.caveMode && !mc.theWorld.canBlockSeeTheSky(px, py, pz)
                && hDist > 16.0D
                && beginSurfaceExitForTarget(mc, explorer)) return;
            BaritoneNavigationBridge.Start direct = explorer.baritoneNavigation
                .startStructureApproach(explorer.target.xCoord, explorer.target.yCoord, explorer.target.zCoord);
            if (direct == BaritoneNavigationBridge.Start.STARTED) {
                structureMove = true;
                explorer.walking = true;
                explorer.searching = false;
                explorer.status = "Rerouting to LootGame";
                return;
            }
            explorer.routeToStructure(mc);
            return;
        }
        routeFailures = 0;
        if (explorer.target != null && LootGameSolverConfig.staircaseEnabled && explorer.selectDigEntrance(mc)) {
            explorer.walking = true;
            explorer.searching = false;
        } else {
            explorer.target = null;
            explorer.rotateSearch(mc);
            searchMove = true;
            searchNext = true;
            searchHandoff = true;
            handoffTicks = 0;
            explorer.status = "Exploring for structures";
        }
    }

    private void advanceStructurePreRouting(Minecraft mc, Explorer explorer) {
        double hDist = Math.hypot(
            mc.thePlayer.posX - explorer.target.xCoord - 0.5D,
            mc.thePlayer.posZ - explorer.target.zCoord - 0.5D);
        if (hDist <= 6.0D || explorer.baritoneNavigation.completed()) {
            preRouting = false;
            preRouteFailures = 0;
            explorer.baritoneNavigation.stop();
            if (mc.thePlayer.isInWater() && explorer.findDryEntrance(mc)) {
                structureMove = false;
                explorer.walking = true;
                explorer.searching = false;
                return;
            }
            BaritoneNavigationBridge.Start start = explorer.baritoneNavigation
                .startStructureApproach(explorer.target.xCoord, explorer.target.yCoord, explorer.target.zCoord);
            if (start == BaritoneNavigationBridge.Start.STARTED) {
                explorer.status = "Walking to LootGame";
            } else if (LootGameSolverConfig.staircaseEnabled && explorer.selectDigEntrance(mc)) {
                structureMove = false;
                explorer.walking = true;
                explorer.searching = false;
            } else {
                structureMove = false;
                explorer.routeToStructure(mc);
            }
        } else if (explorer.baritoneNavigation.state() != BaritoneNavigationBridge.State.RUNNING) {
            if (++preRouteFailures > 3) {
                preRouting = false;
                preRouteFailures = 0;
                recoverStalledStructureMove(mc, explorer);
            } else {
                explorer.baritoneNavigation.startHorizontal(explorer.target.xCoord, explorer.target.zCoord);
            }
        }
    }

    private boolean tickCenterMove(Minecraft mc, Explorer explorer) {
        if (explorer.world != mc.theWorld || mc.thePlayer == null || mc.theWorld == null) {
            explorer.baritoneNavigation.stop();
            centerMove = false;
            explorer.walking = false;
            return false;
        }
        if (explorer.movingToRewardView) {
            double dx = mc.thePlayer.posX - rewardViewX;
            double dz = mc.thePlayer.posZ - rewardViewZ;
            if (rewardApproachProgress(dx, dz)) {
                rewardViewX = mc.thePlayer.posX;
                rewardViewZ = mc.thePlayer.posZ;
                rewardViewStalled = 0;
            } else if (++rewardViewStalled >= 160) {
                rewardViewStalled = 0;
                centerMove = false;
                explorer.stop(mc, "Reward chest approach stalled; trying another position");
                return true;
            }
        } else rewardViewStalled = 0;
        if (explorer.target == null) {
            centerMove = false;
            explorer.stop(mc, "Board center target lost");
            return true;
        }
        double distToCenter = Math.hypot(
            mc.thePlayer.posX - explorer.target.xCoord - 0.5D,
            mc.thePlayer.posZ - explorer.target.zCoord - 0.5D);
        boolean arrived = (distToCenter <= (explorer.movingToRewardView ? 0.75D : 1.5D)
            && Math.abs(Math.floor(mc.thePlayer.boundingBox.minY) - explorer.target.yCoord - 1) <= 2)
            || (explorer.baritoneNavigation.completed() && distToCenter <= (explorer.movingToRewardView ? 1.0D : 2.2D));
        if (arrived) {
            explorer.baritoneNavigation.stop();
            centerMove = false;
            explorer.stop(mc, "At LootGames board center");
            explorer.puzzleCenter.puzzleCenterArrivalPending = true;
        } else if (explorer.baritoneNavigation.state() != BaritoneNavigationBridge.State.RUNNING) {
            explorer.baritoneNavigation.stop();
            centerMove = false;
            explorer.stop(mc, "Baritone could not reach the board center");
        }
        return true;
    }

    public static boolean rewardApproachProgress(double dx, double dz) {
        return dx * dx + dz * dz >= 0.09D;
    }

    public static boolean nearShoreGoal(int x, int y, int z, int[] goal) {
        int dx = x - goal[0], dz = z - goal[2];
        return dx * dx + dz * dz <= 2 && Math.abs(y - goal[1]) <= 1;
    }

    public static int surfaceIdleTicks(int ticks, boolean breaking) {
        return breaking ? 0 : ticks + 1;
    }
}
