# Glyphwright

A survival-friendly building tool for **NeoForge 1.21.1** (made with All the Mods 10 in mind).
It starts as a dormant stone glyph and is kindled, empowered and finally ascended as you progress.

> Working name. Easy to change: `mod_id` in `gradle.properties`, the package name, and the asset folder.

## The tools

| Tier | How you get it | Extra cost per block | Blocks per action |
|---|---|---|---|
| **Dormant Glyph** | Crafting table: stone, lapis, book (vanilla only) | Hunger | 16 |
| **Kindled Glyph** | Enchant a Dormant Glyph with *Kindling* at an enchanting table | XP | 64 |
| **Empowered Glyph** | Crafted from a Kindled Glyph (placeholder recipe) | FE only | 256 |
| **Ascended Glyph** | Creative tab only | Nothing, makes blocks | 32,768 |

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

Your game needs Glyphwright installed (it adds items and rendering), but your launcher can keep it up to date
with [packwiz-installer](https://packwiz.infra.link/tutorials/installing/packwiz-installer/): every time you
press Play, it checks this repo's [`pack/pack.toml`](pack/pack.toml), downloads the newest Glyphwright jar,
verifies its checksum, and replaces the old one. It only touches Glyphwright, never your other mods.

### Prism Launcher (recommended) or MultiMC

1. Install **All the Mods 10** (Add Instance → CurseForge), same version as the server.
2. Download [`packwiz-installer-bootstrap.jar`](https://github.com/packwiz/packwiz-installer-bootstrap/releases/latest)
   and put it in the instance's `minecraft` folder (right-click the instance → Folder → open `minecraft`).
3. Right-click the instance → Edit → Settings → **Custom commands** → enable, and set **Pre-launch command** to:

   ```
   "$INST_JAVA" -jar packwiz-installer-bootstrap.jar https://raw.githubusercontent.com/Dvrkstvr/glyphwright/main/pack/pack.toml
   ```

4. Press Play. The first launch also downloads packwiz-installer itself.

### Other launchers

ATLauncher and the Modrinth App have pre-launch commands too, but they don't provide `$INST_JAVA` and may run
the command from a different folder, so this setup is untested there. The CurseForge app has no pre-launch
commands: download the jar from [Releases](https://github.com/Dvrkstvr/glyphwright/releases) and drop it into
the instance's `mods` folder by hand.
