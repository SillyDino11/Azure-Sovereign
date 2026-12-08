# Azure Sovereign (Fabric, Minecraft 26.3)

A fan-made space-sorcerer moveset inspired by Gojo's kit in Jujutsu Shenanigans, with original move names.
Not yet compiled or play-tested.

## Build the jar
Option A, on a computer: install JDK 25, then run `./gradlew build` (Windows: `gradlew.bat build`).
Option B, no install: put these files (including the hidden `.github` folder) in a new GitHub repository,
open the Actions tab, wait for "build", and download "Artifacts".

The mod is `build/libs/azuresovereign-1.0.0.jar`.

## Install
Fabric Loader for 26.3, plus Fabric API for 26.3 and this jar in the `mods` folder.
For multiplayer, both server and players need it.

## Start
Allow commands in your world (operator on a server), then `/sovereign on`.
Other commands: `/sovereign off`, `/sovereign fill` (fill awakening), `/sovereign refresh` (reset cooldowns).

## Controls (main hand must be empty for right-click)
| Action | Keyboard | Touch / mouse only |
|---|---|---|
| Pick move 1-4 | Z X C V | Sneak + right-click cycles |
| Use picked move | Right-click | Right-click |
| Special: Vanishing Step | R | Pick "Step", right-click |
| Follow-up (after Undertow, Verdict, Crescent) | R | Right-click again quickly |
| Awaken (full meter) | H | Cycle to AWAKEN, right-click |
| Heartbeat Cosmos | R within 3s of awakening | Add an on-screen R button |

Keys can be rebound in Controls. Chests and furnaces still open with an empty hand;
for doors, levers and villagers, hold any item.

## Moves
| Slot | Normal | Awakened (Sevenfold Sight, 60s) |
|---|---|---|
| 1 | Cobalt Undertow: pull and kick up | Abyssal Maelstrom: steerable vortex |
| 2 | Crimson Verdict: bursting red orb | Scarlet Supernova: piercing orb |
| 3 | Thousandfold Tempest: punch barrage | Violet Annihilation: huge purple mass |
| 4 | Twin Crescent: double kick | Boundless Cosmos: freezing domain |
| Special | Vanishing Step: teleport | same |

Heartbeat Cosmos: instant domain, three-phase rush, then burnout.

## Balance
Damage and cooldowns follow published Jujutsu Shenanigans values where available (100 HP scaled to 20).
Ranges and timings are my own approximations. Change `DAMAGE_SCALE` in `Combat.java`
or the cooldown arrays in `AzureSovereign.java`. Moves do not break blocks.

Build files and Gradle wrapper come from FabricMC's fabric-example-mod (CC0).

## License
Copyright (c) 2026 SillyDino11. All rights reserved.
This applies to the original mod code, not to third-party files or properties.
