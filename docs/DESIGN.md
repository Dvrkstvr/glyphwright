# Glyphwright design notes

## Lore and progression: magic → tech

1. **Dormant Glyph**: a carved stone slab. Cheap vanilla recipe. Small edits, costs hunger.
2. **Kindled Glyph**: enchant the Dormant Glyph at an enchanting table with the *Kindling*
   enchantment (data-driven, `data/glyphwright/enchantment/kindling.json`, only fits `#glyphwright:kindleable`).
   The glyph transforms in your inventory. Costs XP per block.
3. **Empowered Glyph**: rune-logic built into a machine. Holds FE (any charger works via the
   NeoForge energy capability). Accepts **upgrade modules**, each with its own recipe.
4. **Ascended Glyph**: no cost, generates blocks, everything unlocked.

Survival tiers **always** consume real blocks. Hunger / XP / FE is an extra cost.

## Build engine

Every tool action goes through one pipeline (`engine/BuildEngine`):

```
intent → plan (List<Placement>) → price check (BlockSource + CostPolicy)
      → queued job, N blocks per tick per player → undo record
```

- `BlockSource`: where blocks come from. Today: player inventory, creative. Later: AE2 / Refined Storage link module.
- `CostPolicy`: hunger, XP, FE or free.
- `ToolTier`: picks the source, cost and size limit. Modules will adjust these.
- Items and costs are taken **at the moment each block is placed**, so a cancelled job loses nothing.
- Only plain item stacks are used (no extra components), so data-bearing items are never eaten or duplicated.
- Each placement fires `BlockEvent.EntityPlaceEvent`; protected spots are skipped and refunded.
- `Shapes` is pure math shared by server and client, so the preview always matches the result.

## Next milestones

1. **Ghost blocks**: translucent block rendering instead of outlines; red tint where you lack blocks.
2. **More shapes**: wall, floor, box, circle. Scroll / radial menu to switch.
3. **Upgrade modules** for the Empowered Glyph: radius, array, mirror, mask, schematic, storage link.
4. **Brushes**: sphere, smooth, flatten, paint surface.
5. **Copy / paste / array** with rotate and mirror.
6. **Schematic import**: `.nbt`, `.schem`, then `.litematic`; server-side size caps and NBT sanitizer.

## Projects: Design mode and Build mode

The mod's signature workflow (`blueprint/Blueprint` is the data model, not wired up yet).

- **Design mode**: fly freely and place *ghost* blocks of any type at no cost, like creative.
  You fly through ghost blocks but **collide with real blocks** (no scouting through walls).
- **Blueprint board**: drop schematics and templates into a project as ghosts and arrange them
  with move / rotate / mirror gizmos.
- **Build mode**: right-click a ghost with the tool and it is filled from your inventory
  (or linked storage). No hotbar swapping. Higher tiers fill rows or areas at once.
- Live material list for the project; ghosts you can't afford show in red.

Open questions: per-player vs. shared (team) projects; where projects are saved (player attachment
vs. world saved data); limits on project size in survival.
