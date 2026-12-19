# an-motion

Gameplay can submit competing action offers in the same tick. Motion coordinates these offers and writes selected actions to the platform's `AnirufTickSink`. [Task scheduling](../docs/task-scheduling.md) manages task lifetimes and resource ownership separately. A running task can lose a lane for one tick and remain active.

## Capability B packages

The Java package root is `mcbot.aniruf.motion`.

| B | Role |
| --- | --- |
| **`actuate/`** | `MotionActuation` shapes movement, look and body turns for the tick sink |
| **`look/`** | `LookTurn`, `GazeProfile`, look shapers, `MotionMovementBearings`, `turn-profile.properties` |
| **`locomotion/`** | `MotionLocomotionShaper` and identity pass-through |
| **`scheduler/`** | Per-tick lane arbitration: `ActionOffer`, `AnirufActionScheduler`, `AnirufSchedulerTickDriver` |
| **`session/`** | `MotionSessionPulseEnrichment` — per-session dig gaze + locomotion posture before `commitPulses` |
| **`steer/`** | `RouteSteering` — route helpers for future locomotion shaping |

### `actuate/`

| Piece | Role |
| --- | --- |
| `domain/MotionLocomotionIntent` | Gameplay locomotion intent (forward, strafe, sprint, sneak) |
| `domain/MotionLookIntent` | Minimal yaw / pitch intent |
| `MotionActuation` | `applyLocomotion(sink, sourceId, priority, intent, shaper)` writes a control offer. `applyLook` and `applyBodyTurn` write pulses. |

### `look/`

| Piece | Role |
| --- | --- |
| `LookTurn` / `GazeProfile` / `src/main/resources/mcbot/aniruf/motion/look/turn-profile.properties` | Critically damped yaw/pitch easing with per-mode caps (SOFT / SOCIAL / COMBAT) |
| `LookTurnMotionShaper` | Stateful shaper: `beginIncrementalStep` each tick, then `applyLook` with `MotionLookStepState` |
| `IdentityMotionLookShaper` | Default pass-through look |

### `locomotion/`

| Piece | Role |
| --- | --- |
| `MotionLocomotionShaper` | Intent → `AnirufLocomotionParam` (humanization curves later) |
| `IdentityMotionLocomotionShaper` | Default pass-through |

### `scheduler/`

| Piece | Role |
| --- | --- |
| `domain/ActionOffer` | One owner's action for a single arbitration tick (`BasicParam`) |
| `ActionLane` | `MOVEMENT`, `LOOK`, `JUMP`, `ATTACK`, `INTERACT` — exclusive per tick, combinable across lanes |
| `AnirufActionScheduler` | Collects offers, picks winners per lane, invokes sinks on `AnirufTickSink` |
| `AnirufSchedulerTickDriver` | `AnirufTickDriver` that runs `scheduler.apply(sink)` each session tick |

#### Scheduling action offers

Create an `AnirufActionScheduler` per session and install an
`AnirufSchedulerTickDriver` constructed with it via `session.setTickDriver(...)`.
On the session tick thread, submit `ActionOffer`s before the driver runs. Each
submission is eligible for that tick only. To keep offering an action, submit it
again on the next tick. `withdraw(owner)` removes all pending offers and tie
preference for that owner.

Each of `MOVEMENT`, `LOOK`, `JUMP`, `ATTACK`, and `INTERACT` can contribute one
winner to the same frame. Higher `effectivePriority` wins. Ties favor the last
tick's winner if it offers again, then the smallest owner ID. For the same
owner, lane, and priority, the latest submission wins.

Each winner writes to the tick sink. Movement goes to `control()`, look, body
turns and jump to `pulses()`, and dig, use and melee requests to `activity()`.
The platform resolves control inputs, commits pulses and advances activities.
The scheduler has no dependency on task queues. The integration above requires
an explicit driver installation by the caller.

`AnirufSliceLaunches` (in `aniruf`) replaces the installed driver during slice playback. Before
launching a slice, save `session.tickDriver()`, suspend offer production, and
withdraw the active scheduler owners to clear their pending offers. The caller
can check the slice driver's `isFinished()` after a tick. On completion or an
explicit stop, restore the saved driver with `session.setTickDriver(savedDriver)`
and resume submitting fresh offers.

### `steer/`

| Piece | Role |
| --- | --- |
| `RouteSteering` | `groundForward`, `UphillLook`, corner slowdown, pitch helpers |

## Smoothed look (`GazeProfile` + `LookTurnMotionShaper`)

Keep one `LookTurnMotionShaper` per entity. Initialize it once and advance it each action tick.

```java
// Once per entity
LookTurnMotionShaper shaper = new LookTurnMotionShaper(GazeProfile.COMBAT);

// Each action tick
shaper.beginIncrementalStep(entityKey, entityAge, new MotionStepFrame(sequence));

MotionLookIntent intent = new MotionLookIntent();
intent.setYaw(targetYaw);
intent.setPitch(targetPitch);

MotionActuation.applyLook(
        sink,
        intent,
        shaper,
        new MotionLookStepState(currentYaw, currentPitch));
```

`MotionLookIntent` carries **targets**; `MotionLookStepState` carries the live head pose and optional `deltaSeconds` (default one game tick). Use `GazeProfile.SOFT` or `SOCIAL` for idle / social glances.

For pass-through look, use `MotionActuation.applyLook(sink, intent)` or `IdentityMotionLookShaper.INSTANCE`.

### `session/`

Forge tick commit calls **`aniruf`** `AnirufSessionPulseEnrichment`, which delegates here. All pulse writes use `MotionActuation` (`applyLook`, `applyBodyTurn`); extension modules must not `collector.pulses().put(AnirufActionKeys.*)` for motion.

**Locomotion posture**: while forward/strafe control is active, head yaw and pitch ease toward travel heading and horizontal (`GazeProfile.SOFT`); body yaw eases from `EntityView.bodyYaw()` when exposed, with a one-tick snap when torso lag exceeds ~30° from travel heading (so run animations stay upright after dig gaze).

## Dependencies

- `api :common` — `AnirufParam`, `McbotException`
- `implementation :platform:api` — `AnirufTickDriver`, `AnirufTickSink` and motion parameters

No Forge / loader types in this module. No dependency on `aniruf`.
