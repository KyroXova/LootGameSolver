# LootGameSolver 3.2.0

This minor release fixes storage backpack unloading reliability, underground Baritone navigation stalls, room-watchdog interference, and ceiling head-bumping during route and puzzle movement.

**Full comparison:** [3.1.1...3.2.0](https://github.com/KyroXova/LootGameSolver/compare/3.1.1...3.2.0).

## Fixed in 3.2.0

### Storage and backpack unloading

- Waits cleanly for container close and cursor synchronization between backpacks and chests instead of aborting mid-unload.
- Retries transient backpack open or withdrawal failures per bag and moves on to remaining backpacks instead of failing the entire storage trip.
- Completes `FINAL_DEPOSIT` cleanly when withdrawn ledger items are empty and no movable items remain.
- Keeps the player at storage on deposit failure instead of warping back to the dungeon with a full inventory.

### Explorer navigation, room exit, and watchdog

- Prevents `startHorizontal` from forcing `surfaceOnly` while underground so Baritone can mine out of tunnels and rooms.
- Adds stall detection and 3D/mining fallbacks for structure and outward search moves, and widens the surface-exit search radius.
- Fixes `isInsideDungeonRoom` to check the player's current Y level when targeting distant structures, and suppresses `RoomOpenWatchdog` while actively exiting or returning.
- Prevents route and tile followers from jumping under solid ceilings, clears obstructions along return routes, and stops search look overrides from fighting Baritone mining.
- Allows toggling holograms and suppresses camera steering while automation is paused.
