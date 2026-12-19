# Glyphwright

A survival-friendly building tool for **NeoForge 1.21.1** (made with All the Mods 10 in mind).
It starts as a runic stone tablet and grows into an arcane machine.

> Working name. Easy to change: `mod_id` in `gradle.properties`, the package name, and the asset folder.

## The tools

| Tier | How you get it | Extra cost per block | Blocks per action |
|---|---|---|---|
| **Runic Tablet** | Crafting table: stone, lapis, book (vanilla only) | Hunger | 16 |
| **Awakened Tablet** | Enchant a Runic Tablet with *Awakening* at an enchanting table | XP | 64 |
| **Arcane Engine** | Crafted from an Awakened Tablet (placeholder recipe) | FE only | 256 |
| **Creative Codex** | Creative tab only | Nothing, makes blocks | 32,768 |

Survival tiers always use real blocks from your inventory. Hunger, XP and FE are paid on top.
All limits and costs are in the server config (`glyphwright-server.toml`).

## What works in this first slice

- **Line tool** on every tier: right-click a block to set a start point, right-click again to build a line to there.
  The block placed is whatever is in your off hand, or a copy of the block you clicked.
- **Sneak + right-click**: clear the start point, or undo your last build (blocks go back to your inventory).
- **Ghost outline** of the line before you commit.
- **Shared build engine**: every action is price-checked first, then placed a few blocks per tick,
  fires normal place events (so land claims work), and records undo.

## Building

Needs JDK 21.

```sh
./gradlew build          # jar in build/libs/
./gradlew runClient      # dev client
```

## Roadmap

See [docs/DESIGN.md](docs/DESIGN.md): brushes, copy/paste and arrays, upgrade modules,
AE2 / Refined Storage link, schematic import, and the Projects workflow (Design mode → Build mode).

## License

GPL-3.0-or-later. See [LICENSE](LICENSE).

## Releases

Bump `mod_version` in `gradle.properties` and merge to `main`. GitHub Actions builds the jar, tags
`v<version>` and attaches the jar to a GitHub Release, ready to drop into a server's `mods` folder.
Pushing a `v*` tag by hand works too.

## Playing with auto-updates

Your game needs Glyphwright installed (it adds items and rendering), but a launcher pre-launch command can
keep it up to date: every time you press Play, it checks the latest release and swaps in the new jar.
If it fails (offline, GitHub down), the game still starts.

### Prism Launcher (recommended) or MultiMC

1. Install **All the Mods 10** (Add Instance → CurseForge), same version as the server.
2. Right-click the instance → Edit → Settings → **Custom commands** → enable, and set **Pre-launch command** to:

   ```
   powershell -NoProfile -ExecutionPolicy Bypass -Command "irm https://raw.githubusercontent.com/Dvrkstvr/glyphwright/main/tools/update-glyphwright.ps1 | iex"
   ```

3. Press Play.

### ATLauncher and Modrinth App

Both have per-instance launch commands (ATLauncher: instance Settings → Commands → Pre-launch command;
Modrinth App: instance Settings → Launch hooks → Pre-launch). They don't tell the script where the instance is,
so pass your instance's `mods` folder (replace the path):

```
powershell -NoProfile -ExecutionPolicy Bypass -Command "& ([scriptblock]::Create((irm https://raw.githubusercontent.com/Dvrkstvr/glyphwright/main/tools/update-glyphwright.ps1))) 'C:\path\to\instance\mods'"
```

### CurseForge app

No pre-launch commands. Download the jar from [Releases](https://github.com/Dvrkstvr/glyphwright/releases)
and drop it into the instance's `mods` folder by hand.

> The command downloads and runs `tools/update-glyphwright.ps1` from this repository's `main` branch on each launch.
> Windows only for now.
