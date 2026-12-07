# LootGameSolver 3.2.0

This minor release resolves paused-automation control issues, storage/backpack unloading failures, underground Baritone navigation stalls, room-watchdog interference, ceiling head-bumping, puzzle-solving movement slowdowns, and staircase/surface exit loops.

**Full comparison:** [3.1.1...3.2.0](https://github.com/KyroXova/LootGameSolver/compare/3.1.1...3.2.0).

## Fixed in 3.2.0

### Paused automation controls (#12)

- Allow toggling hologram rendering (`[H]`) while automation is paused.
- Stop camera steering (`ExplorerCamera` and yaw/pitch overrides) while Explorer automation is paused so manual player camera control is preserved.

### Storage and backpack unloading

- Wait up to 40 ticks for container closing, cursor clearing, and hurt-time settling in `BackpackStorageUnload` and `MarkedStorageDeposit` instead of aborting mid-unload on the tick after `closeScreen()`.
- Retry transient backpack open or withdrawal failures per bag (up to 2 attempts) and skip to remaining backpacks instead of failing the entire storage trip.
- Complete `FINAL_DEPOSIT` cleanly in `StorageDepositCoordinator` when `MarkedStorageDeposit` finishes with `FULL_OR_UNAVAILABLE` if `ledger.empty()` and no movable items remain.
- Keep the player at storage with a clear failure message when deposit cannot finish instead of warping back to the dungeon with a full inventory and unemptied backpacks.

### Explorer navigation, room exit, and watchdog

- Prevent `BaritoneNavigationBridge.startHorizontal` from enabling `surfaceOnly` while underground or inside a staircase shaft so Baritone can mine out of tunnels and rooms.
- Add `isAtOpenSurface` clearance checks (sky visibility, surface height, and at least 2 open neighboring columns) so surface exits do not terminate prematurely inside a staircase shaft and loop back underground.
- Add `beginSurfaceExitForTarget` so underground structures beyond 16 blocks exit to the surface first while preserving the target, then route across the surface once outside, and handle `BUSY` Baritone handoffs without immediately falling back to `GroundPathfinder`.
- Update `findSurfaceGoal` to search outward slope distances (radius 8–36) so Baritone exits rooms cleanly instead of reversing back into room corners.
- Add stall detection (`160` idle non-mining ticks) and bounded `preRouteFailures` fallbacks to `BaritoneTransitCoordinator` for structure and outward search routes.
- Fix `RoomExit.isInsideDungeonRoom` to fall back to the player's current Y level when targeting distant structures, check room discovery every 5 ticks, suppress `RoomOpenWatchdog` while actively exiting or returning, and reset the watchdog when no reward cluster or puzzle exists.
- Fix `ExcavationPlanner.stairStep` Z-centering (`0.5D` instead of `0.2D`), pop reached current-block entries from `excavationRoute`, and verify upward ceiling clearance in `stepOntoExcavatedColumn`.

### Movement, ceiling headroom, and faster puzzle solving

- Prevent `ExplorerRouteFollower`, `ExplorerRouteNavigator`, and `PuzzleTileNavigator` from jumping under solid ceilings (`footY + 2`), and enable `clearRoomExitObstruction` for all return steps.
- Stop `BaritoneTransitCoordinator.tickSearchMove` from overriding look pitch while Baritone is running or mining.
- Allow `SolverSession` to interact with in-reach visible tiles while `PuzzleTileNavigator` is moving (stopping movement only when Sudoku reverse sneak-clicking is required), stop walking immediately once a visible tile enters reach (`<= 3.8` blocks), and smoothly steer toward approaching tiles.
