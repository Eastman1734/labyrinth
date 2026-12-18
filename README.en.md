# Labyrinth

A tilt-controlled ball-in-a-maze game for Wear OS, built for the Galaxy Watch Ultra.
Tilt your wrist and guide a ball through a circular maze to the hole in the center.

## Screenshots

Real screenshots from a Galaxy Watch Ultra.

<table>
<tr>
<td align="center"><img src="docs/images/screens/01-splash.png" width="260" alt="Splash screen"><br>Splash screen</td>
<td align="center"><img src="docs/images/screens/02-easy-blue.png" width="260" alt="Easy level"><br>An easy level (cool blue)</td>
<td align="center"><img src="docs/images/screens/03-mid-green.png" width="260" alt="Mid-tier level"><br>A mid-tier level (green)</td>
</tr>
<tr>
<td align="center"><img src="docs/images/screens/04-parallax.png" width="260" alt="Parallax walls"><br>Parallax: the walls lean with the tilt of the watch</td>
<td align="center"><img src="docs/images/screens/05-hard-red.png" width="260" alt="Hard level"><br>A hard level (red)</td>
<td align="center"><img src="docs/images/screens/06-neutral-tilt.png" width="260" alt="Setting the neutral tilt"><br>Long press sets the current tilt as neutral: hold still</td>
</tr>
</table>
## Gallery

These images are rendered from the game's own code (the maze generator and the physics
engine), not screenshots of the watch.

**All 30 levels.** Six tiers from 5 to 10 rings. Color shows difficulty, from cool blue to red.

![All 30 levels](docs/images/1-levels-overview.png)

**One route to the center.** Every maze is perfect: fully connected, with exactly one route from the outer ring to the hole.

![Solution path](docs/images/2-solution-path.png)

**Ball physics.** A path produced by the physics engine: a solid rolling sphere with rolling resistance, wall contact and friction, steered by tilt only.

![Ball path](docs/images/3-ball-physics-trail.png)

**Super game.** An endless mode with a procedural maze generator: always 10 rings, each level the longest of 8 generated candidates.

![Super game](docs/images/4-super-game.png)

**Difficulty.** Solution length grows through the campaign and stays high in the Super game.

![Difficulty by solution length](docs/images/5-difficulty-curve.png)
## Gameplay

The maze is a set of concentric rings. Your wrist is the controller: tilt the watch and
the ball rolls downhill, bounces off walls, and slows down on its own. Reach the hole in
the center to finish the level. Your best time is saved for every level.

## Ball physics

The ball is simulated as a solid rolling sphere, so it feels like a real marble, not a
sliding dot:

- Rolling acceleration of (5/7)*g along the slope of the tilt.
- Rolling resistance: the ball stays put at very small tilt angles (under about 0.7 degrees).
- Wall bounces with restitution and wall friction. Gentle contacts do not jitter.
- The gyroscope adds rotating-frame effects (Coriolis, centrifugal and Euler forces),
  so twisting your wrist actually pushes the ball.
- Shaking the watch jolts the ball (LIVE sensor mode), or you can switch to CALM mode,
  which ignores jerks and follows only the gravity direction.
- Substepped, collision-exact simulation: the ball never tunnels through a wall, and the
  result is independent of frame rate. This is verified by fuzz tests.

Everything is tunable in Settings: gravity, wall friction, bounciness, rolling resistance,
sensor mode, auto-zero for the neutral tilt, and haptic strength. Strong wall hits give a
short haptic tap.

## Levels

- 30 levels in 6 tiers of 5, from 5 to 10 rings.
- Inside each tier, levels are ordered by solution length, so difficulty rises steadily.
- Maze color shows difficulty: cool blue-grey, then green, yellow and finally red.
- Every maze is a perfect maze, fully solvable, with passages wide enough for the ball.
- Mazes come from fixed seeds, so every player gets exactly the same levels.
- Beat all 30 levels to unlock a pixel-art ending cartoon with a chiptune victory theme.

## Super game

An endless mode with a procedural maze generator, set at the highest difficulty: 10 rings,
the most the ball can still fit through. For every level the generator creates
8 candidate mazes and keeps the one with the longest solution. Solutions run 171-215 cells,
harder than anything in the campaign. Levels keep coming as long as you keep finishing
them, and your longest streak is saved as a record.

## Also

- Parallax walls with a 3D look that follows the tilt of the watch.
- 8-bit menu music and a 10-language interface.
- Frame skipping when the watch is held still, to save battery.