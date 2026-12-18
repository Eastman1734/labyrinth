# Labyrinth

**English** | [Русский](README.ru.md) | [한국어](README.ko.md)

A tilt-controlled ball-in-a-maze game for Wear OS, made for the Galaxy Watch Ultra.
Tilt your wrist and roll the ball through a round maze to the hole in the center.

<table>
<tr>
<td align="center"><img src="docs/images/screens/01-splash.png" width="260" alt="Splash screen"><br>Splash screen</td>
<td align="center"><img src="docs/images/screens/02-easy-blue.png" width="260" alt="Easy level"><br>An easy level (cool blue)</td>
<td align="center"><img src="docs/images/screens/03-mid-green.png" width="260" alt="Mid-tier level"><br>A mid-tier level (green)</td>
</tr>
<tr>
<td align="center"><img src="docs/images/screens/04-parallax.png" width="260" alt="Parallax walls"><br>The walls lean with the tilt of the watch</td>
<td align="center"><img src="docs/images/screens/05-hard-red.png" width="260" alt="Hard level"><br>A hard level (red)</td>
<td align="center"><img src="docs/images/screens/06-neutral-tilt.png" width="260" alt="Setting the neutral tilt"><br>Long press sets the current tilt as neutral</td>
</tr>
</table>

## Where it comes from

Labyrinth is inspired by the Soviet ball-in-a-maze puzzle: a round handheld toy with
concentric ring walls, where you tilt the toy in your hands and try to bring a small ball
to the center.

The goal was to make that old puzzle genuinely interesting on a watch, and that is hard.
The screen is tiny, there is no toy to hold, and a flat dot sliding around feels like
nothing. So the ball behaves like a real one: it speeds up as it rolls, slows down on its
own and bounces off the walls. The mazes are built so that the passages are always wide
enough for the ball, and every level has exactly one way through.

The people who tested it liked it.

## The game

- **30 levels** in six tiers, from 5 to 10 rings. Inside a tier the way to the center gets
  longer from level to level. The color of the maze shows the difficulty: cool blue for easy
  levels, then green, yellow, and finally red. Your best time on every level is saved.
- **Super game.** An endless mode: the game generates a new maze every time, always at the
  hardest size (10 rings). For each level it builds 8 candidates and keeps the one with the
  longest way through, so there are no easy levels here. Your longest streak is saved as a
  record.
- **Ball physics.** The ball rolls like a solid sphere, with rolling resistance, bounces off
  the walls and friction. The gyroscope counts too: turn your wrist and the ball is pushed
  by that as well. Gravity, bounciness, friction and vibration can be tuned in Settings.
- **Looks and sound.** The walls lean as you tilt the watch (parallax), hard hits give a
  short haptic tap, the menu plays 8-bit music, and after the last level there is a
  pixel-art ending.
- **10 languages:** English, Russian, Spanish, French, German, Portuguese, Italian,
  Chinese (Simplified), Japanese, Korean.
- **Battery friendly:** when you hold the watch still, the game stops redrawing the screen.

### Controls

Tilt the watch to roll the ball. Tap to pause. Long press sets the current tilt as neutral.

## Install

Requires Wear OS 3 or newer. Download the APK from
[Releases](https://github.com/Eastman1734/labyrinth/releases/latest). It is a debug-signed
build for installing by hand, not a Google Play release.

On the watch, turn on Developer options and Wireless debugging. Then, from a computer with
adb:

```
adb pair <ip:pairing-port> <code>
adb connect <ip:port>
adb install -r labyrinth-0.8.1.apk
```

On Windows you can also use `tools\install.ps1` from this repository.

## License

- Free for non-commercial use and for testing.
- If you like the game, please pay US$1 per copy.
- Companies, corporations and other organizations: use only under an agreement and a paid
  contract with me, the author.

To pay or to discuss an agreement, contact me through my GitHub profile
([@Eastman1734](https://github.com/Eastman1734)). The full text is in
[LICENSE.txt](LICENSE.txt) and is the one that counts.

## For developers

The project has a pure Kotlin core (maze generator, physics, sensor input) and a Wear OS app
on top of it. On Windows, the scripts in `tools\` check your environment, build the APK and
install it on the watch:

```powershell
.\tools\doctor.ps1     # what is installed, what is missing
.\tools\build.ps1      # core tests + debug APK
.\tools\install.ps1 -Connect <ip:port> -Logcat
```

More details (in Russian): [docs/dev-notes.ru.md](docs/dev-notes.ru.md).

## More pictures

These images are rendered from the game's own code (the maze generator and the physics
engine), not screenshots of the watch.

All 30 levels:

![All 30 levels](docs/images/1-levels-overview.png)

Super game levels:

![Super game](docs/images/4-super-game.png)

<details>
<summary>More renders</summary>

One route to the center. Every maze is perfect: fully connected, with exactly one way from
the outer ring to the hole.

![Solution path](docs/images/2-solution-path.png)

A ball path produced by the physics engine, steered by tilt only.

![Ball path](docs/images/3-ball-physics-trail.png)

Solution length grows through the campaign and stays high in the Super game.

![Difficulty by solution length](docs/images/5-difficulty-curve.png)

</details>

---

Made by Alex Balin & Claude.
