package com.charonsecho;

import com.charonsecho.gates.SoulGates;
import com.charonsecho.war.WarMarks;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Live settings — config/charons-echo.properties. Written with defaults on
 * first run; edit and restart (or rejoin) to apply.
 */
public final class CharonConfig {

    /** New sets default to this footprint (blocks square). */
    public static volatile int setDefaultSize = 96;
    /** Hard ceiling a set creator can ask for. */
    public static volatile int setMaxSize = 256;
    /** Seconds the body lies in state before the ghost auto-rises. */
    public static volatile int wakeTimeoutSeconds = 60;
    /** Leash radius (blocks) around the death anchor for ghosts. */
    public static volatile double ghostTetherRadius = 24.0;
    /** Skip the ghost walk: 1 = ferry the dead the moment the wake ends. */
    public static volatile int instantFerry = 0;
    /** Charon's toll without an obol: percent of the grave's XP taken. */
    public static volatile int tollXpPercent = 50;
    /** The Broker's price for one Stygian Seed, in emeralds. */
    public static volatile int orchardSeedPrice = 32;
    /** How many orchard trees one player may have planted at once. */
    public static volatile int orchardTreeCap = 3;
    /** Loaded ticks from seedling to the small tree (48000 = 40 real minutes). */
    public static volatile int orchardStage1Ticks = 48000;
    /** Loaded ticks from small tree to the grown tree. */
    public static volatile int orchardStage2Ticks = 72000;
    /** Loaded ticks per sculk face closing over a growing fruit (5 faces). */
    public static volatile int orchardFruitFaceTicks = 2400;
    /** Loaded ticks a sealed fruit takes to ripen. */
    public static volatile int orchardFruitSealTicks = 6000;
    /** Loaded ticks a tree rests after a full harvest before budding again. */
    public static volatile int orchardDormancyTicks = 24000;
    /** Real days the mother's owner may be absent before the line dies. */
    public static volatile int motherAbsenceDays = 30;
    /** The seed listens: dancing near a seedling speeds stage 1 up to this multiple. */
    public static volatile int orchardDanceMultiplier = 3;
    /** The harvest dance: group dancing speeds fruit (1 on, 0 off). */
    public static volatile int orchardFruitDance = 1;
    /** The War Below the Moon: 1 = burning (default), 0 = peaceful graveyard. */
    public static volatile int war = 1;
    /** Minutes of war service that earn a free resurrection. */
    public static volatile int warServiceMinutes = 15;
    /** Seconds shaved off the service clock per enemy downed. */
    public static volatile int warKillCreditSeconds = 30;
    /** Seconds ADDED to the clock when an enlisted player is downed. */
    public static volatile int warDownedPenaltySeconds = 60;
    /** Restless soldiers fielded at the front at once. */
    public static volatile int warRestlessCap = 8;
    /** Hollow Wind VEXES fielded at the front at once. */
    public static volatile int warWindCap = 3;
    /** Hollow Wind BREEZES fielded at once (loud — keep them scarce). */
    public static volatile int warBreezeCap = 1;
    /** Hard ceiling for all combatants around the active front. */
    public static volatile int warMobCap = 32;
    /** War golem max health (vanilla is a boss-tier 100). */
    public static volatile int warGolemHealth = 40;
    /** War golem attack damage (vanilla averages ~14 with a launch). */
    public static volatile int warGolemDamage = 6;
    /** The Restless rise armed with grave goods: 0 = bare bones, 1 = kits. */
    public static volatile int warKits = 1;
    /** Groundskeeper golems per field — the Keepers' muscle in the war. */
    public static volatile int warGolemCount = 2;
    /** Faction scoreboard teams: 1 = on (friendly-fire protection), 0 = off
     *  (replay/filming compatibility — team packets break replay seeking). */
    public static volatile int warTeams = 1;
    /** War marks: casualties paint the ground (sculk/cleanse). 0 = off. */
    public static volatile int warMarks = 1;
    /** Soul Gates: 0 = off, 1 = gamemasters only, 2 = any player (default). */
    public static volatile int soulGates = 2;
    /** Smallest aperture (interior air blocks) a Soul Gate may have. */
    public static volatile int soulGateMinArea = 6;
    /** Largest aperture (interior air blocks) a Soul Gate may have. */
    public static volatile int soulGateMaxArea = 64;
    /** Newest tolled items shown on the Vault's trophy wall. */
    public static volatile int vaultDisplayLimit = 12;
    /** The Keeper's ransom in Charon's Obols. */
    public static volatile int vaultRansomObols = 2;
    /** The Keeper's ransom in XP levels (the alternative price). */
    public static volatile int vaultRansomLevels = 30;
    /** Real days before an unransomed item is forfeited to Charon. */
    public static volatile int vaultExpiryDays = 30;
    /** Longest river span /charon bridge will tile (blocks, marker to marker). */
    public static volatile int bridgeMaxSpan = 48;

    private CharonConfig() {}

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("charons-echo.properties");
        Properties p = new Properties();
        try {
            if (Files.exists(file)) {
                try (InputStream in = Files.newInputStream(file)) {
                    p.load(in);
                }
            }
            setDefaultSize = clamp(inted(p, "set-default-size", setDefaultSize), 32, 1024);
            setMaxSize = clamp(inted(p, "set-max-size", setMaxSize), setDefaultSize, 1024);
            wakeTimeoutSeconds = clamp(inted(p, "wake-timeout-seconds", wakeTimeoutSeconds), 5, 600);
            ghostTetherRadius = clamp(inted(p, "ghost-tether-radius", (int) ghostTetherRadius), 8, 256);
            instantFerry = clamp(inted(p, "instant-ferry", instantFerry), 0, 1);
            tollXpPercent = clamp(inted(p, "toll-xp-percent", tollXpPercent), 0, 100);
            orchardSeedPrice = clamp(inted(p, "orchard-seed-price", orchardSeedPrice), 1, 4096);
            orchardTreeCap = clamp(inted(p, "orchard-tree-cap", orchardTreeCap), 1, 64);
            orchardStage1Ticks = clamp(inted(p, "orchard-stage1-ticks", orchardStage1Ticks), 200, 12000000);
            orchardStage2Ticks = clamp(inted(p, "orchard-stage2-ticks", orchardStage2Ticks), 200, 12000000);
            orchardFruitFaceTicks = clamp(inted(p, "orchard-fruit-face-ticks", orchardFruitFaceTicks), 100, 12000000);
            orchardFruitSealTicks = clamp(inted(p, "orchard-fruit-seal-ticks", orchardFruitSealTicks), 100, 12000000);
            orchardDormancyTicks = clamp(inted(p, "orchard-dormancy-ticks", orchardDormancyTicks), 100, 12000000);
            motherAbsenceDays = clamp(inted(p, "mother-absence-days", motherAbsenceDays), 1, 3650);
            orchardDanceMultiplier = clamp(inted(p, "orchard-dance-multiplier", orchardDanceMultiplier), 1, 5);
            orchardFruitDance = clamp(inted(p, "orchard-fruit-dance", orchardFruitDance), 0, 1);
            war = clamp(inted(p, "war", war), 0, 1);
            warServiceMinutes = clamp(inted(p, "war-service-minutes", warServiceMinutes), 1, 1440);
            warKillCreditSeconds = clamp(inted(p, "war-kill-credit-seconds", warKillCreditSeconds), 0, 3600);
            warDownedPenaltySeconds = clamp(inted(p, "war-downed-penalty-seconds", warDownedPenaltySeconds), 0, 3600);
            warRestlessCap = clamp(inted(p, "war-restless-cap", warRestlessCap), 0, 64);
            warWindCap = clamp(inted(p, "war-wind-cap", warWindCap), 0, 64);
            warBreezeCap = clamp(inted(p, "war-breeze-cap", warBreezeCap), 0, 64);
            warMobCap = clamp(inted(p, "war-mob-cap", warMobCap), 4, 128);
            warGolemHealth = clamp(inted(p, "war-golem-health", warGolemHealth), 10, 1024);
            warGolemDamage = clamp(inted(p, "war-golem-damage", warGolemDamage), 1, 100);
            warKits = clamp(inted(p, "war-kits", warKits), 0, 1);
            warGolemCount = clamp(inted(p, "war-golem-count", warGolemCount), 0, 8);
            warTeams = clamp(inted(p, "war-teams", warTeams), 0, 1);
            warMarks = clamp(inted(p, "war-marks", warMarks), 0, 1);
            soulGates = clamp(inted(p, "soul-gates", soulGates), 0, 2);
            soulGateMinArea = clamp(inted(p, "soul-gate-min-area", soulGateMinArea), 1, 256);
            soulGateMaxArea = clamp(inted(p, "soul-gate-max-area", soulGateMaxArea),
                    soulGateMinArea, 1024);
            vaultDisplayLimit = clamp(inted(p, "vault-display-limit", vaultDisplayLimit), 0, 45);
            vaultRansomObols = clamp(inted(p, "vault-ransom-obols", vaultRansomObols), 1, 64);
            vaultRansomLevels = clamp(inted(p, "vault-ransom-levels", vaultRansomLevels), 1, 1000);
            vaultExpiryDays = clamp(inted(p, "vault-expiry-days", vaultExpiryDays), 1, 3650);
            bridgeMaxSpan = clamp(inted(p, "bridge-max-span", bridgeMaxSpan), 14, 128);

            // Always write the full file back — documented, sectioned, current.
            Files.createDirectories(file.getParent());
            Files.writeString(file, documentedFile());
        } catch (IOException e) {
            System.out.println("[CharonsEcho] config load failed (using defaults): " + e);
        }
    }

    /** The config file, written with a manual for every knob. */
    private static String documentedFile() {
        return """
            # ============================================================
            #  CHARON'S ECHO — edit values, then restart (or rejoin) to apply.
            #  Comments are regenerated on every start; only values persist.
            #  Time note: 20 ticks = 1 second. Tick-based clocks only run
            #  while the relevant chunk is LOADED.
            # ============================================================

            # ---- The Studio (builder sets) ----

            # Footprint (blocks square) a new builder set gets when no size is
            # given to /charon set new.  Range 32-1024.  Default 96.
            set-default-size=%d

            # The largest set a builder may request.  Range 32-1024 (never
            # below set-default-size).  Default 256.
            set-max-size=%d

            # ---- The death loop ----

            # Seconds the body lies in state (the wake screen) before the
            # ghost rises automatically.  Range 5-600.  Default 60.
            # Longer gives friends more time to lay an obol on the body.
            wake-timeout-seconds=%d

            # Leash radius (blocks) around the death site while a ghost is
            # still in the living world.  Range 8-256.  Default 24.
            ghost-tether-radius=%d

            # Skip the ghost walk entirely: the moment the wake ends, Charon
            # ferries the dead straight to their grave in the Echo — no
            # portal, no walk.  The wake itself (and obol donations at the
            # body) still happen.  For packs that want death to move fast.
            # 1 = instant ferry, 0 = the ghost walks (default).
            instant-ferry=%d

            # Charon's toll: percent of the grave's XP levels taken when a
            # dead player pays with memory instead of an obol.
            # Range 0-100.  Default 50.  0 makes death nearly free —
            # the obol and the war stop mattering.
            toll-xp-percent=%d

            # ---- The Stygian Orchard ----

            # The Broker's price for one Stygian Seed, in emeralds.
            # Range 1-4096.  Default 32.  The orchard is the ONLY mint for
            # obols (4 Tollfruit = 1 coin; wild elders in the graveyard bear
            # fruit too) — a tree pays out forever, so price seeds like the
            # investment they are.
            orchard-seed-price=%d

            # Planted trees one player may have at once.  Range 1-64.
            # Default 3.  Raising this multiplies obol income per player.
            orchard-tree-cap=%d

            # Loaded ticks from seedling to the small tree.
            # Default 48000 (about 40 real minutes near the tree).
            orchard-stage1-ticks=%d

            # Loaded ticks from small tree to the grown tree.
            # Default 72000 (about 60 real minutes).  Stage1 + stage2 is the
            # full growing time — and the length of a vigil, for those who
            # keep one.
            orchard-stage2-ticks=%d

            # Loaded ticks for EACH of the five sculk faces to close over a
            # growing fruit.  Default 2400 (about 2 minutes per face).
            orchard-fruit-face-ticks=%d

            # Loaded ticks a fully sealed fruit takes to ripen into the
            # glowing froglight.  Default 6000 (about 5 minutes).
            orchard-fruit-seal-ticks=%d

            # Loaded ticks a tree rests after a FULL harvest before budding
            # again.  Default 24000 (about 20 minutes).  At defaults a tree
            # yields roughly one fruit batch per 35 minutes.
            orchard-dormancy-ticks=%d

            # Real-world days the mother tree's owner may stay offline before
            # the elder line dies.  Range 1-3650.  Default 30.
            mother-absence-days=%d

            # THE SEED LISTENS.  It is a sculk sensor: moving, jumping, and
            # dancing near a seedling feeds it vibration and speeds stage one
            # up to this multiple (walking ~2x, hard dancing hits the cap).
            # Mobs count here too — a shuffling pen feeds a SEEDLING fine.
            # Range 1-5.  Default 3.  1 disables the dance entirely.
            orchard-dance-multiplier=%d

            # THE HARVEST DANCE.  Living players dancing at a fruiting tree
            # hurry it along: 1 dancer = 1.25x, 2 = 1.5x, 3 = 1.75x,
            # 4+ = 2x.  Mobs never count for fruit — income requires people.
            # Works at wild elders too.  1 = on, 0 = off.  Default 1.
            orchard-fruit-dance=%d

            # ---- The War Below the Moon ----

            # The war itself.  1 = the eternal war burns at the newest field
            # (default).  0 = a PEACEFUL graveyard: no armies muster, nothing
            # fights, and the stone offers only the fare and the toll (no
            # oath).  The keepers stay on as quiet groundskeepers; anyone
            # under arms when the war goes quiet is stood down, and their
            # service clock holds its place should the war return.
            war=%d

            # Minutes of war service that earn a free resurrection.
            # Range 1-1440.  Default 15.  Should feel slower than paying but
            # faster than re-grinding the XP toll — that is the balance point.
            war-service-minutes=%d

            # Seconds shaved off the service clock for each enemy downed.
            # Range 0-3600.  Default 30.  0 = flat sentence, fighting optional.
            war-kill-credit-seconds=%d

            # Seconds ADDED when an enlisted player is downed.  Range 0-3600.
            # Default 60.  This is what makes the war's PvP mean something.
            war-downed-penalty-seconds=%d

            # Restless soldiers (parched/bogged/stray) fielded at the front
            # at once.  Range 0-64.  Default 8.  The biggest lever on battle
            # size and mob count — lower this first if the front causes lag.
            war-restless-cap=%d

            # Hollow Wind VEXES at the front at once.  Range 0-64.  Default 3.
            # 0 removes vexes entirely.
            war-wind-cap=%d

            # Hollow Wind BREEZES at the front at once.  Range 0-64.
            # Default 1.  Breezes are loud and knock everything around —
            # keep them scarce.  0 = the Wind becomes pure vex.
            war-breeze-cap=%d

            # Hard ceiling for ALL combatants around the active front,
            # including Keepers. Individual faction caps still apply below
            # this shared budget. Range 4-128. Default 32. This prevents an
            # accidentally generous configuration from creating an
            # unbounded targeting workload.
            war-mob-cap=%d

            # War golem max health.  Range 10-1024.  Default 40 (vanilla is a
            # boss-tier 100).  Two soldiers' worth of health feels right.
            war-golem-health=%d

            # War golem attack damage.  Range 1-100.  Default 6 (3 hearts;
            # vanilla averages ~14 and one-shots half the Restless).
            # The launch knockback stays — that is the golem's signature.
            war-golem-damage=%d

            # The Restless rise armed with their grave goods: mismatched
            # pieces of chain, iron, and buried gold, swords to match.
            # Nothing they wear ever drops.  1 = armed (default), 0 = bare.
            war-kits=%d

            # Groundskeeper golems per field.  Range 0-8.  Default 2 —
            # one golem couldn't hold the yard once the archers were armed.
            war-golem-count=%d

            # Faction scoreboard teams.  1 = on (default): allies never hurt
            # each other.  0 = off: no team packets at all — set this when
            # recording with replay mods (team packets break replay seeking);
            # stray arrows may start same-side brawls, which is your problem.
            war-teams=%d

            # The war leaves marks: every casualty paints the ground it fell
            # on.  Fallen Keepers bloom sculk (golem graves sometimes grow a
            # sensor); fallen Restless are cleansed back to pale ground; the
            # Wind leaves a fleck.  Marks only touch natural open ground —
            # never stones, builds, or tributes — and FREEZE forever when a
            # field fills: the war's permanent record.  1 = on, 0 = off.
            war-marks=%d

            # ---- Soul Gates ----

            # Who may raise a Soul Gate: build a CLOSED frame of gilded
            # blackstone in a vertical plane — ANY shape (arches, rings,
            # crooked doors; diagonal joints seal) — and touch it with a
            # Charon's Obol.  The coin is spent, the gate opens.  Gates in
            # the living world lead to the graveyard arrival; graveyard
            # gates lead back through the gate you last used.  Breaking the
            # frame closes the door.  0 = off, 1 = gamemasters only,
            # 2 = any player (default; the obol is the price).
            soul-gates=%d

            # Soul Gate aperture size, in interior air blocks.  Range
            # 1-256 / min-1024.  Defaults 6 and 64 — a humble door up to
            # a grand mausoleum arch.  The frame around it can be any size.
            soul-gate-min-area=%d
            soul-gate-max-area=%d

            # ---- Charon's Vault ----

            # The Vault opens when a gamemaster posts the Vault Keeper: place
            # a gilded blackstone block in the graveyard, CROUCH, and touch
            # it with a Charon's Obol (the coin is spent; an upright touch
            # tries to open a Soul Gate instead).  The Keeper stands on the
            # plinth; the wall behind him displays the newest tolled items.
            # With a Keeper posted, the stone offers a fourth way back: PAY
            # IN KIND — Charon takes the most valuable item from the grave
            # (material tier, then rarity, enchantments, and stack weight)
            # and hangs it in the Vault; everything else returns to you.
            # Breaking the plinth dismisses the Keeper and withdraws the
            # offer; the ledger keeps its goods for when he is re-posted.

            # Newest tolled items shown on the trophy wall.  Range 0-45.
            # Default 12.  0 hides the wall; the ledger and ransom still work.
            vault-display-limit=%d

            # The Keeper's ransom, paid in Charon's Obols.  Range 1-64.
            # Default 2.  The owner picks obols OR levels, not both.
            vault-ransom-obols=%d

            # The Keeper's ransom, paid in XP levels.  Range 1-1000.
            # Default 30.  Keep it well above the toll — the Vault is the
            # expensive road back, or nobody will fear it.
            vault-ransom-levels=%d

            # Real-world days before an unransomed item is forfeited to
            # Charon forever.  Range 1-3650.  Default 30.
            vault-expiry-days=%d

            # ---- Bridges ----

            # Gravekeepers span the river: place CHISELED DEEPSLATE on each
            # bank with a wall sign reading "bridge" mounted on the RIVER
            # side of the stone — the two signs must face each other across
            # the water — then run /charon bridge near one stone.
            # The mod finds the paired stone, lays an abutment at each bank,
            # and tiles span segments between; the stones dissolve into the
            # bridge.  This is the longest marker-to-marker span it will
            # attempt.  Range 14-128.  Default 48.
            bridge-max-span=%d
            """.formatted(setDefaultSize, setMaxSize, wakeTimeoutSeconds,
                (int) ghostTetherRadius, instantFerry,
                tollXpPercent, orchardSeedPrice, orchardTreeCap,
                orchardStage1Ticks, orchardStage2Ticks, orchardFruitFaceTicks,
                orchardFruitSealTicks, orchardDormancyTicks, motherAbsenceDays,
                orchardDanceMultiplier, orchardFruitDance,
                war, warServiceMinutes, warKillCreditSeconds, warDownedPenaltySeconds,
                warRestlessCap, warWindCap, warBreezeCap, warMobCap,
                warGolemHealth, warGolemDamage,
                warKits, warGolemCount, warTeams, warMarks, soulGates,
                soulGateMinArea, soulGateMaxArea,
                vaultDisplayLimit, vaultRansomObols, vaultRansomLevels, vaultExpiryDays,
                bridgeMaxSpan);
    }

    private static int inted(Properties p, String key, int def) {
        try {
            return Integer.parseInt(p.getProperty(key, Integer.toString(def)).trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
