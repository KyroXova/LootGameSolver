# LootGameSolver 3.2.0

This minor release resolves paused-automation control issues, storage/backpack unloading failures, full-inventory solver hand stalls, underground Baritone navigation stalls, room-watchdog interference, ceiling head-bumping, puzzle-solving movement slowdowns, and chest-pit/staircase exit loops.

**Full comparison:** [3.1.1...3.2.0](https://github.com/KyroXova/LootGameSolver/compare/3.1.1...3.2.0).

## Fixed in 3.2.0

### Paused automation controls (#12)

- Allow toggling hologram rendering (`[H]`) while automation is paused.
- Stop camera steering (`ExplorerCamera` and yaw/pitch overrides) while Explorer automation is paused so manual player camera control is preserved.

### Storage, backpack unloading, and full-inventory puzzle recovery

- Extract `StorageScreenWait` with separate bounded waits (up to 40 ticks) for hurt-time, cursor clearing, and container closing across `BackpackStorageUnload` and `MarkedStorageDeposit`, and guard `closeScreenIfCursorEmpty` so items on the cursor are never dropped.
- Retry transient backpack open or withdrawal failures per bag (up to 2 attempts), track `skipped` bags separately from `finished` bags, and return `FAILED` if any bag was skipped so incomplete unloads cannot report success.
- Add `isSafeChestOpener` hotbar selection in `MarkedStorageDeposit` (allowing safe `Item`, `ItemBlock`, and `ItemFood` stacks while rejecting tools, buckets, wrenches, and backpacks) and widen chest approach range to 16 blocks.
- Add post-unload `BogoDropOffBridge` fallback in `StorageDepositCoordinator` with bounded throttle retries (max 3) and ledger reconciliation (`snapshotMovableStacks` / `reconcileBogoDepositedLedger`) before checking completion.
- Complete `FINAL_DEPOSIT` cleanly in `StorageDepositCoordinator` when `MarkedStorageDeposit` finishes with `FULL_OR_UNAVAILABLE` if `ledger.empty()` and no movable items remain, and keep the player at storage on deposit failure instead of warping back with a full inventory.
- Automatically run trash cleanup, backpack packing (`preLootPacker`, including open-screen ticking), or a storage recovery trip (stopping `PuzzleTileNavigator` first and resuming the puzzle on return) when `SolverSession` cannot free an empty hand/hotbar slot.

### Explorer navigation, room exit, and watchdog

- Prevent `BaritoneNavigationBridge.startHorizontal` from enabling `surfaceOnly` while underground or inside a staircase shaft so Baritone can mine out of tunnels and rooms.
- Add `isAtOpenSurface` clearance checks (sky visibility, surface height, and at least 2 open neighboring columns) so surface exits do not terminate prematurely inside a staircase shaft and loop back underground.
- Add bounded `beginSurfaceExitForTarget` (max 2 attempts per target) so underground structures beyond 16 blocks exit to the surface first while preserving the target, and add `beginPendingStructureHandoff` / `structureWaiting` retries when Baritone returns `BUSY`.
- Update `findSurfaceGoal` to search outward slope distances (radius 8–36) so Baritone exits rooms cleanly instead of reversing back into room corners.
- Prefer `baritoneCoordinator.beginSurfaceExit` in `Explorer.finishPuzzle` after solving or chest looting (falling back to `startRoomExitSearch` / `beginDiggingToSurface`), persist `chestPitJumpTimedOut` with Baritone surface-exit fallback after 40 ticks in `ExplorerRouteNavigator`, and recover targetless empty-route stalls in `ExplorerGoalCoordinator`.
- Add stall detection (`160` idle non-mining ticks) and bounded `preRouteFailures` fallbacks to `BaritoneTransitCoordinator` for structure and outward search routes.
- Fix `RoomExit.isInsideDungeonRoom` to fall back to the player's current Y level when targeting distant structures, check room discovery every 5 ticks, suppress `RoomOpenWatchdog` while actively exiting or returning, and reset the watchdog when no reward cluster or puzzle exists.
- Fix `ExcavationPlanner.stairStep` Z-centering (`0.5D` instead of `0.2D` via `ensureCenteredForStairStep`), pop reached current-block entries from `excavationRoute`, and verify upward ceiling clearance in `stepOntoExcavatedColumn`.

### Movement, ceiling headroom, and faster puzzle solving

- Prevent `ExplorerRouteFollower`, `ExplorerRouteNavigator`, and `PuzzleTileNavigator` from jumping under solid ceilings (`footY + 2`), and enable `clearRoomExitObstruction` for all return steps.
- Stop `BaritoneTransitCoordinator.tickSearchMove` from overriding look pitch while Baritone is running or mining.
- Allow `SolverSession` to interact with in-reach visible tiles while `PuzzleTileNavigator` is moving (stopping movement only when Sudoku reverse sneak-clicking is required), stop walking immediately once a visible tile enters reach (`<= 3.8` blocks), guard zero horizontal distance before normalizing `dx`/`dz`, and smoothly steer toward approaching tiles.
