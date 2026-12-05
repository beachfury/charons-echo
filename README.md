# Charon's Echo

**Death, reimagined.** When you die, your items don't scatter — Charon takes them.
A soul-fire portal rises where you fell, and your ghost must cross into
*Charon's Echo*, an endless dusk-lit graveyard dimension, to stand at your own
grave and settle with the Ferryman. Every death digs a headstone. The graveyard
**is** the history of your server.

Built for the CurseForge **Minecraft ModJam 2026 — "Echoes of the Past."**

## The death loop

1. **You die.** Your body lies in state for a minute — friends can kneel and lay
   a **Charon's Obol** on you to pay your fare.
2. **You rise as a ghost** — invisible but for a wisp of soul-fire, tethered to
   where you fell, until you walk into the portal.
3. **You arrive at your own grave** in Charon's Echo, and touch the stone.
   Charon offers three ways back:
   - **Pay the fare** — one Charon's Obol, soul-bound through death. Obols
     are minted only from the orchard: four Tollfruit make one coin (see
     The Stygian Orchard, below).
   - **Pay the toll** — a cut of your XP.
   - **Pay in kind** — where a Vault Keeper is posted, Charon takes your most
     valuable item to his trophy wall; ransom it back later, or lose it forever.
   - **Take the oath** — enlist in the War Below the Moon and pay with time.
4. **Resurrection at the stone** — items, XP, and a portal home to where you fell.
   Beds never mattered.

## The world of the dead

- **Server-side only** — vanilla Java clients and Bedrock players (via Geyser)
  join with no client mod and no resource pack.
- **Local singleplayer is supported** — install the same jar in the local
  Fabric profile. Minecraft's integrated server runs the mod; no separate
  client-side companion is involved.
- **A unique graveyard per world** — monochrome hills seeded from your world:
  pale moss, gravel scree, sculk vales, a winding river, hand-built withered
  trees, and grave fields that spiral outward as the dead accumulate, each
  behind its own lych gate with a living ledger sign.
- **The church** on the plateau: the **Broker** sells Stygian Seeds, the
  **Scrivener** hands out free books so the dead can write their stories, and
  the **Book of the Dead** rests on the lectern.
- **The crypt grows with the dead** — the barrow portal in the church takes
  you down a hand-built stairwell to the week room, where seven day-shelves
  hold a rolling week of the fallen. The first death of every month breaks
  the seal and opens that month's hall: a calendar laid out on the floor,
  one shelf per day, aligned like the month's own page. A year-old server
  has a corridor twelve halls deep.
- **Grave books and flower tributes** — the Scrivener hands out free books;
  write your death story into your stone. The living shift-click flowers onto
  graves (one per mourner — the only color in this world), and the most-mourned
  soul is crowned **Death of the Week**.
- **Memorials, not lists** — everywhere the dead are recorded, they appear as
  their own head, with their date, cause, grave location, and flowers. Click a
  memorial to read their story, or (from within the graveyard) walk straight
  to their stone.

## The Stygian Orchard

Buy a **Stygian Seed** from the Broker and plant it in the overworld. It grows
(in its own time) into a withered tree that hangs **Tollfruit** from its
chains — sculk seals each fruit, then it ripens into glowing amber. Four
Tollfruit craft one obol. The tree drops nothing else, ever: felling it
(netherite axe, a slow ritual) returns only its seed. Wild elders in the
graveyard bear fruit too — the one thing the living may take from the dead's
world. And some trees are more than they seem.

## The War Below the Moon

An eternal three-sided war, fought at the newest grave field: iron golem and
creaking **Keepers** hold the yards, the risen **Restless** tear at them, and
the **Hollow Wind** raids both. The war cannot see the living — walk through
it untouched. Only the enlisted dead are real to it: take the oath, receive a
loaned kit, fight (enemies downed shave your sentence), and serve out your
clock for a free resurrection. Enlisted players of opposing banners can fight
each other — defeat costs service time, never items. Filled fields become
settled ground; the front marches on.

## In the works / coming soon

- **The Crossing** — death becomes a journey: the dead wake on a particle
  bridge over the void and walk the procession to the platforms where
  their choices wait, instead of simply appearing in the graveyard.
- **A moonlit sky** — an optional skybox with real moon phases over the
  eternal night.
- **More of everything** — headstones, trees, gates, and whole style families
  (sets) grow over time; server builders can author their own in the Studio
  today.
- **A Minecraft 26.1.2 build** and formal Bedrock/Geyser verification.

## Requirements

- Charon's Echo **1.4.0**
- Minecraft **26.3** (Fabric) — a **26.2** build is also provided
  for servers not ready to move
- [Fabric API](https://modrinth.com/mod/fabric-api) — that's it;
  [sgui](https://github.com/Patbox/sgui) is bundled inside the jar

Every timer, price, cap, and war knob lives in
`config/charons-echo.properties`, written as a documented manual. Set
`war=0` for a peaceful graveyard — no fighting, no oath, keepers stay on
as groundskeepers. Modpacks
that want death to move fast can set `instant-ferry=1` — the wake still
happens, but the ghost walk is skipped and the dead arrive at their grave
the moment it ends. Death portals only ever rise somewhere the ghost can
actually reach; when nowhere qualifies (a sealed pocket, the void), Charon
ferries the soul across automatically. `/charon revive <player>` works from
the server console and RCON.

## Performance and world safety

Charon's active systems sleep when nobody is using them. Soul Gates breathe
only near players, graveyard staff are tracked instead of rediscovered by a
dimension-wide scan, war targeting is spread across ticks, orchard mob checks
are sampled, and new-chunk decoration uses a time-budgeted queue that pastes
at most one structure per tick.

World ledgers are batched, compressed away from the server tick, and replaced
atomically. Before replacing a ledger the mod preserves its previous good copy
beside it as `*.dat.bak`; if the primary file is damaged, the backup is read
automatically. Shutdown waits for queued ledger writes to finish.

Large-server owners should keep `war-mob-cap` at its default of 32 unless they
have profiled the active front. This shared ceiling prevents the individual
faction settings from accidentally creating an excessive battle.

## Upgrading an existing world

Charon's Echo never rebuilds an existing landmark by surprise: each one is
remembered in its own file under `world/charons_echo/`, and upgrading is a
choice. To regenerate ONE thing after an update — always with the server
STOPPED (singleplayer counts):

| You want | Do this |
|---|---|
| The latest church build | Delete `world/charons_echo/church.dat` — the church re-pastes on next start and re-reads its markers. ⚠ The graveyard **arrival point** lives in this file too: after the re-paste, stand where arrivals belong and run `/charon spawn here`. |
| The crypt re-carved (e.g. a church re-paste covered the stair mouth) | Delete `world/charons_echo/crypt.dat` — the stairwell and week room re-carve from the lodestone, and every month hall re-derives itself from the grave records. Nothing is lost. |
| New fences on an old field | `/charon refence <field>` or `/charon refence all` (gamemaster) — tears out the old ring and gate, rebuilds with the current fence kit at the current ring. |
| A spawn shrine raised | `/charon shrine` (gamemaster) — pastes the hand-built shrine where you stand, facing you. Consecrate its frame with an obol to open the gate. |
| Decorations re-scattered | `/charon rebuild-decor` |
| Headstones re-pasted | `/charon rebuild-graves` |
| All Soul Gates closed | Delete `world/charons_echo/gates.dat` — the frames stay standing, the breath stops; re-consecrate with an obol. |

**Never delete `graves.dat`, `fields.dat`, or their `.bak` files.** They ARE
your server's history — every soul, every plot, every field. There is no
rebuilding those. The backups are automatic recovery copies, not old clutter.

## For builders: the Studio

All landmark builds (headstones, trees, gates, the church, crypt pieces) are
hand-built structure templates, authored in the Studio — a flat builders-only
world:

- `/charon studio` — enter (gamemasters and rostered gravekeepers only; add
  builders with `/charon builder add <player>`)
- Build inside a plot outline; your build's front faces its label sign. You may
  dig below grade — coffins, roots, floors, and foundations ship.
- `/charon plot new <category> <name>` stakes a plot,
  `/charon export [name]` captures it, `/charon place <name>` reviews it.
- **Bridges:** place chiseled deepslate on each bank with a wall sign
  reading `bridge` on the river side of the stone — the two signs face each
  other across the water — then `/charon bridge` near either stone. The mod
  measures the river and tiles the bridge kit across it; the stones dissolve
  into the abutments.
- **The crypt, re-sunk:** one stone this time — place chiseled deepslate
  with a wall sign reading `crypt` or `stairwell`; the sign's face is the
  way the portal doorway will look (sign and doorway share a direction),
  and the stairwell chains down away behind it. Then `/charon crypt` near
  the stone. Any earlier crypt is entombed, its mouth walled shut, and the
  month halls regrow from the ledger at the new site.
- Sets (style families): `/charon set new <name> [size]`, with a
  trust/approve/reopen lifecycle. Each graveyard region draws from ONE set.

**EXPORT = SAVE.** Studio builds are just blocks; templates are forever. The
Studio self-restores every exported build at server start.

## License

MIT
