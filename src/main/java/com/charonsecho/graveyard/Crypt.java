package com.charonsecho.graveyard;

import com.charonsecho.CharonsEcho;
import com.charonsecho.CharonStorage;
import com.charonsecho.death.GraveManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The crypt — PLACEHOLDER architecture, carved in code beneath the church
 * from the lodestone marker: a stairwell descending below the rivers, the
 * WEEK ROOM with seven day-shelves (a rolling week of the dead — click a
 * shelf, read that day's ledger, open their books), and the sealed north
 * arch where the year's halls will one day open.
 *
 * The builder's crypt kit (crypt_stairwell / crypt_week / crypt_room /
 * crypt_corridor / crypt_seal) replaces this carving when it exists —
 * the shelves and their meaning stay.
 */
public final class Crypt {

    private static final int FLOOR_Y = 38; // below the rivers, as the dead prefer
    /** The template crypt's actual floor: the stairwell chain descends in
     *  whole units — each unit's flights drop four blocks — from wherever
     *  the lodestone starts, so the floor lands at or just below FLOOR_Y.
     *  Persisted per world. */
    private static int floorY = FLOOR_Y;

    private static Path file;
    private static boolean built;
    /** 0 = legacy code-carved crypt (pre-1.4 worlds); 1 = the hand-built
     *  template crypt. Old worlds keep their layout until a crypt.dat reset. */
    private static int layout;
    private static final BlockPos[] SHELVES = new BlockPos[7];
    /** The spine: where the north corridor leaves the week room. */
    private static int spineX = Integer.MIN_VALUE;
    private static int spineZ;

    // ---- the template crypt's FRAME. All its geometry is authored with the
    //      portal opening facing SOUTH (descent runs north, spine runs west)
    //      and rotated into place: origin is the entrance marker, facing is
    //      the way the opening looks — the way its sign pointed.
    private static int originX, originY, originZ;
    private static net.minecraft.core.Direction facing = net.minecraft.core.Direction.SOUTH;
    /** The spine's z line in LOCAL (authored) coordinates. */
    private static int spineLZ;

    private static Rotation frameRot() {
        return switch (facing) {
            case WEST -> Rotation.CLOCKWISE_90;
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** Local (authored, opening-faces-south) offsets to world coordinates. */
    private static BlockPos world(int lx, int y, int lz) {
        return switch (facing) {
            case WEST -> new BlockPos(originX - lz, y, originZ + lx);
            case NORTH -> new BlockPos(originX - lx, y, originZ - lz);
            case EAST -> new BlockPos(originX + lz, y, originZ - lx);
            default -> new BlockPos(originX + lx, y, originZ + lz);
        };
    }

    private static int localX(BlockPos p) {
        return switch (facing) {
            case WEST -> p.getZ() - originZ;
            case NORTH -> originX - p.getX();
            case EAST -> originZ - p.getZ();
            default -> p.getX() - originX;
        };
    }

    private static int localZ(BlockPos p) {
        return switch (facing) {
            case WEST -> originX - p.getX();
            case NORTH -> originZ - p.getZ();
            case EAST -> p.getX() - originX;
            default -> p.getZ() - originZ;
        };
    }

    /** A box given in local coordinates; box() normalizes the corners. */
    private static void boxL(ServerLevel level, int lx1, int y1, int lz1,
            int lx2, int y2, int lz2, net.minecraft.world.level.block.Block block) {
        BlockPos a = world(lx1, y1, lz1);
        BlockPos b = world(lx2, y2, lz2);
        box(level, a.getX(), y1, a.getZ(), b.getX(), y2, b.getZ(), block);
    }

    private static void buryL(ServerLevel level, int lx1, int y1, int lz1,
            int lx2, int y2, int lz2) {
        boxL(level, lx1, y1, lz1, lx2, y2, lz2, Blocks.DEEPSLATE);
    }

    /** A centered paste given in local coordinates and the authored rotation. */
    private static void pasteAtL(ServerLevel level, StructureTemplate template,
            int lcx, int bottomY, int lcz, Rotation authored) {
        BlockPos c = world(lcx, bottomY, lcz);
        pasteAt(level, template, c.getX(), bottomY, c.getZ(), authored.getRotated(frameRot()));
    }

    private static net.minecraft.core.Direction dirL(net.minecraft.core.Direction authored) {
        return frameRot().rotate(authored);
    }
    /** Month halls carved so far: "yyyy-MM" -> that hall's ledger shelf. */
    private static final java.util.Map<String, BlockPos> MONTHS =
            new java.util.concurrent.ConcurrentHashMap<>();

    private Crypt() {}

    public static void register() {
        // The shelves keep their own census: refreshed every minute (which
        // also rolls the week over at midnight) and on every burial.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (built && server.getTickCount() % 1200 == 0) {
                refreshShelves(server);
            }
        });
        // Day-shelves: the ONE interactable in the crypt. Server decides;
        // client forwards (the house rule). SUCCESS also stops vanilla
        // chiseled-bookshelf slot fiddling.
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.dimension() != CharonsEcho.GRAVEYARD_DIM || !built) {
                return InteractionResult.PASS;
            }
            int idx = shelfIndex(hit.getBlockPos());
            // Template halls are calendars (a shelf per day); legacy halls
            // keep their single whole-month shelf.
            long hallDay = idx < 0 && layout == 1 ? dayOfHallShelf(world, hit.getBlockPos()) : -1;
            String month = idx < 0 && layout == 0 ? monthOfShelf(hit.getBlockPos()) : null;
            if (idx < 0 && hallDay < 0 && month == null) return InteractionResult.PASS;
            if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
            if (idx >= 0) {
                openDay(sp, idx);
            } else if (hallDay >= 0) {
                openHallDay(sp, LocalDate.ofEpochDay(hallDay));
            } else {
                openMonth(sp, month);
            }
            return InteractionResult.SUCCESS;
        });
    }

    /**
     * Which calendar day a clicked hall shelf stands for, as an epoch day —
     * or -1. Nothing is stored per shelf: every cell derives from its hall's
     * anchor (row 0, column 0), the month's length, and the weekday of its
     * first, whichever way the crypt faces.
     */
    private static long dayOfHallShelf(net.minecraft.world.level.Level level, BlockPos pos) {
        if (!level.getBlockState(pos).is(Blocks.CHISELED_BOOKSHELF)) return -1;
        for (var e : MONTHS.entrySet()) {
            BlockPos anchor = e.getValue();
            if (pos.getY() != anchor.getY()) continue;
            boolean north = localZ(anchor) < spineLZ;
            int side = north ? 1 : -1;
            int c = side * (localX(pos) - localX(anchor));
            int r = side * (localZ(pos) - localZ(anchor));
            if (c < 0 || c > 6 || r < 0 || r > 5) continue;
            LocalDate first = LocalDate.parse(e.getKey() + "-01");
            int day = r * 7 + c - (first.getDayOfWeek().getValue() - 1) + 1;
            if (day < 1 || day > first.lengthOfMonth()) continue;
            return first.withDayOfMonth(day).toEpochDay();
        }
        return -1;
    }

    /** A hall calendar cell: that one day's dead, wherever in history. */
    private static void openHallDay(ServerPlayer player, LocalDate day) {
        String label = day.format(DateTimeFormatter.ofPattern("MMM d, yyyy"));
        var fallen = new java.util.ArrayList<GraveManager.Grave>();
        for (GraveManager.Grave grave : GraveManager.all()) {
            if (grave.epochMillis <= 0) continue;
            LocalDate graveDay = Instant.ofEpochMilli(grave.epochMillis)
                    .atZone(ZoneId.systemDefault()).toLocalDate();
            if (!graveDay.equals(day)) continue;
            fallen.add(grave);
        }
        fallen.sort((a, b) -> Long.compare(b.gameTime, a.gameTime));
        player.level().playSound(null, player.blockPosition(),
                SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 0.8f, 0.7f);
        GraveUi.openList(player, "Fallen " + label, fallen, null,
                "No one fell this day.", 0, null);
    }

    private static String monthOfShelf(BlockPos pos) {
        for (var e : MONTHS.entrySet()) {
            if (e.getValue().equals(pos)) return e.getKey();
        }
        return null;
    }

    private static int shelfIndex(BlockPos pos) {
        for (int i = 0; i < 7; i++) {
            if (SHELVES[i] != null && SHELVES[i].equals(pos)) return i;
        }
        return -1;
    }

    // ---------------------------------------------------------------- carving

    public static void ensure(MinecraftServer server) {
        if (built) return;
        ServerLevel graveyard = server.getLevel(CharonsEcho.GRAVEYARD_DIM);
        BlockPos marker = Church.cryptMarker();
        if (graveyard == null || marker == null) return;
        // The church's lodestone starts the default crypt: opening facing
        // south into the nave, descent running north under the yard.
        buildAt(server, graveyard, marker, net.minecraft.core.Direction.SOUTH);
    }

    /**
     * /charon crypt — the bridge doctrine, one stone: place CHISELED
     * DEEPSLATE with a wall sign reading "crypt" or "stairwell"; the sign's
     * face is the way the portal opening looks (sign and doorway share a
     * direction), and the descent runs away behind it. Any earlier crypt is
     * entombed and the halls regrow from the ledger at the new site.
     */
    public static int place(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        if (level.dimension() != CharonsEcho.GRAVEYARD_DIM) {
            player.sendSystemMessage(Component.literal(
                    "The crypt belongs to the dead — sink it in Charon's Echo.")
                    .withStyle(net.minecraft.ChatFormatting.RED));
            return 0;
        }
        var marker = nearestCryptMarker(level, player.blockPosition(), 12);
        if (marker == null) {
            player.sendSystemMessage(Component.literal(
                    "No crypt stone nearby: place chiseled deepslate with a sign reading"
                    + " \"crypt\" or \"stairwell\" — the sign faces the way the doorway will.")
                    .withStyle(net.minecraft.ChatFormatting.RED));
            return 0;
        }
        BlockPos at = marker.getFirst();
        net.minecraft.core.Direction face = marker.getSecond();
        // The stone has served; the portal pastes over it, the sign dissolves.
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos sp = at.relative(d);
            if (level.getBlockState(sp).getBlock()
                    instanceof net.minecraft.world.level.block.WallSignBlock) {
                level.setBlock(sp, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        boolean ok = buildAt(level.getServer(), level, at, face);
        if (!ok) {
            player.sendSystemMessage(Component.literal(
                    "The crypt kit is missing from this build.")
                    .withStyle(net.minecraft.ChatFormatting.RED));
            return 0;
        }
        level.playSound(null, at, SoundEvents.BELL_RESONATE, SoundSource.AMBIENT, 1.0f, 0.5f);
        player.sendSystemMessage(Component.literal(
                "The earth opens: the crypt descends " + face.getOpposite()
                + " of the stone, its doorway facing " + face + ".")
                .withStyle(net.minecraft.ChatFormatting.DARK_PURPLE));
        return 1;
    }

    /** Chiseled deepslate wearing a "crypt"/"stairwell" wall sign, near pos. */
    private static com.mojang.datafixers.util.Pair<BlockPos, net.minecraft.core.Direction>
            nearestCryptMarker(ServerLevel level, BlockPos near, int r) {
        com.mojang.datafixers.util.Pair<BlockPos, net.minecraft.core.Direction> best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(near.offset(-r, -4, -r), near.offset(r, 4, r))) {
            if (!level.getBlockState(p).is(Blocks.CHISELED_DEEPSLATE)) continue;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos sp = p.relative(d);
                BlockState state = level.getBlockState(sp);
                if (!(state.getBlock() instanceof net.minecraft.world.level.block.WallSignBlock)) {
                    continue;
                }
                if (state.getValue(net.minecraft.world.level.block.state.properties
                        .BlockStateProperties.HORIZONTAL_FACING) != d) continue;
                if (!(level.getBlockEntity(sp) instanceof SignBlockEntity sign)) continue;
                boolean named = false;
                for (Component line : sign.getText(SignTextSlot.FRONT).getMessages(false)) {
                    String s = line.getString().trim().toLowerCase(java.util.Locale.ROOT);
                    if (s.contains("crypt") || s.contains("stairwell")) { named = true; break; }
                }
                if (!named) continue;
                double dist = p.distSqr(near);
                if (dist < bestD) {
                    bestD = dist;
                    best = com.mojang.datafixers.util.Pair.of(p.immutable(), d);
                }
            }
        }
        return best;
    }

    /** The whole template crypt, built in the frame (marker, facing). */
    private static boolean buildAt(MinecraftServer server, ServerLevel graveyard,
            BlockPos marker, net.minecraft.core.Direction face) {
        var manager = server.getStructureTemplateManager();
        var vestibule = manager.get(Identifier.fromNamespaceAndPath(CharonsEcho.MOD_ID, "crypt_stairwell_1"));
        var weekRoom = manager.get(Identifier.fromNamespaceAndPath(CharonsEcho.MOD_ID, "crypt_week_1"));
        if (vestibule.isEmpty() || weekRoom.isEmpty()) {
            System.out.println("[CharonsEcho] crypt kit missing — crypt not built");
            return false;
        }

        // A crypt already stands? Seal it in its own frame before moving on:
        // its underground body entombed, its portal mouth walled shut.
        if (built && layout == 1) {
            buryL(graveyard, -64, floorY - 2, -160, 20, Math.min(originY - 1, 52), -8);
            buryL(graveyard, -3, floorY - 2, -160, 3, originY - 1, -4);
            boxL(graveyard, -1, originY, -5, 1, originY + 3, 1, Blocks.DEEPSLATE_BRICKS);
            MONTHS.clear();
        }

        originX = marker.getX();
        originY = marker.getY();
        originZ = marker.getZ();
        facing = face;
        int my = originY;
        BlockState floor = Blocks.POLISHED_DEEPSLATE.defaultBlockState();

        // ---- the hand-built crypt: the barrow portal stands AT THE TOP,
        //      where the marker stood, and the same stairwell unit chains
        //      down, four blocks a flight — in at feet-level template y6,
        //      off the last stair at y2 — until the crypt floor lies below
        //      the waterline. Start it at y200 and the chain simply grows.
        int units = Math.max(1, (int) Math.ceil((my - FLOOR_Y) / 4.0));
        floorY = my - 4 * units;

        // Entomb every older digging first — legacy carves and earlier
        // layouts alike get sealed in the rock before the new crypt forms.
        buryL(graveyard, -64, floorY - 2, -160, 20, Math.min(my - 1, 52), -8);

        // The stairwell template is an open-topped trench by design — right
        // for the portal at the surface, wrong underground, where its kept
        // air would carve a scar across the yard. Unit 1 gets the surface it
        // disturbs put back exactly; deeper units get a rock roof.
        java.util.Map<BlockPos, BlockState> surface = new java.util.HashMap<>();
        for (int k = 0; k < units; k++) {
            int grade = my - 4 * k;            // this unit's entrance feet-level
            int lcz = -3 - 7 * k;
            // Any unit whose seal reaches the surface band gets the ground
            // it disturbs snapshotted and put back exactly. The portal at
            // k = 0 stands in the open on purpose, but the template's empty
            // upper layers must not carve whatever roof, beam, or wall
            // stands over it — those cells are snapshotted too, and only
            // the holes the paste opened are healed (its own crown stays).
            boolean nearSurface = k >= 1 && grade + 8 >= my - 1;
            int snapLo = k == 0 ? my + 4 : my - 1;
            boolean snap = nearSurface || k == 0;
            if (snap) {
                for (int lx = -3; lx <= 3; lx++) {
                    for (int y = snapLo; y <= grade + 8; y++) {
                        for (int lz = lcz - 3; lz <= lcz + 3; lz++) {
                            BlockPos p = world(lx, y, lz);
                            graveyard.getChunk(p.getX() >> 4, p.getZ() >> 4);
                            surface.put(p, graveyard.getBlockState(p));
                        }
                    }
                }
            }
            buryL(graveyard, -3, grade - 7, lcz - 3, 3, Math.min(grade + 8, my - 1), lcz + 3);
            pasteAtL(graveyard, vestibule.get(), 0, grade - 6, lcz, Rotation.NONE);
            // Solid ground under any of the template's floor openings.
            boxL(graveyard, -3, grade - 7, lcz - 3, 3, grade - 7, lcz + 3, floor.getBlock());
            if (k >= 2) {
                buryL(graveyard, -3, grade + 4, lcz - 3, 3, Math.min(grade + 8, my - 1), lcz + 3);
            }
            if (snap) {
                boolean partial = k == 0;
                surface.forEach((p, s) -> {
                    if (!partial || (graveyard.getBlockState(p).isAir() && !s.isAir())) {
                        graveyard.setBlock(p, s, 2);
                    }
                });
                surface.clear();
            }
        }

        // ---- the week room past the last unit's arch. ----
        int lastNorth = -6 - 7 * (units - 1);
        int zc = lastNorth - 8;                // the spine's z line (room center)
        buryL(graveyard, -7, floorY - 2, zc - 7, 7, floorY + 7, zc + 7);
        pasteAtL(graveyard, weekRoom.get(), 0, floorY - 1, zc, Rotation.NONE);

        // Every junction, punched only after every paste is down — a later
        // unit's shell would re-seal an earlier unit's doorway. The passage
        // is door-width: the next unit's entrance face carries its own frame
        // pillars, and off the last stair (feet at grade - 4) you step
        // straight through onto the next entrance landing at the same level.
        for (int k = 0; k < units; k++) {
            int grade = my - 4 * k;
            int lcz = -3 - 7 * k;
            boxL(graveyard, 0, grade - 4, lcz - 4, 0, grade - 2, lcz - 3, Blocks.AIR);
        }
        // Open the room's entrance wall to the last landing.
        boxL(graveyard, -1, floorY, zc + 7, 1, floorY + 2, zc + 8, Blocks.AIR);
        // The seven day-shelves are wherever the builder put them.
        var found = scanShelvesL(graveyard, -7, floorY - 1, zc - 7, 15, 8, 15);
        for (int i = 0; i < 7; i++) {
            SHELVES[i] = i < found.size() ? found.get(i) : null;
        }
        if (found.size() != 7) {
            System.out.println("[CharonsEcho] crypt week room has " + found.size()
                    + " shelves (expected 7)");
        }
        // The sealed spine runs off to the portal's local west (the far wall
        // belongs to the day-shelves); halls alternate to either side of it.
        spineLZ = zc;
        BlockPos spineRef = world(-8, floorY, zc);
        spineX = spineRef.getX();              // kept for the built-guard
        spineZ = spineRef.getZ();
        layout = 1;
        ensureSpine(graveyard, 0);
        built = true;
        save();
        refreshShelves(server);
        System.out.println("[CharonsEcho] the crypt is built from the kit, doorway facing "
                + facing + ": week room at " + world(0, floorY, zc).toShortString()
                + " with " + found.size() + " day-shelves");
        return true;
    }

    // ------------------------------------------------- template-crypt helpers

    /** Solid earth around a paste site — the crypt sits in rock, not caves. */
    private static void bury(ServerLevel level, int x1, int y1, int z1, int x2, int y2, int z2) {
        box(level, x1, y1, z1, x2, y2, z2, Blocks.DEEPSLATE);
    }

    private static void box(ServerLevel level, int x1, int y1, int z1,
            int x2, int y2, int z2, net.minecraft.world.level.block.Block block) {
        BlockState state = block.defaultBlockState();
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int zz = Math.min(z1, z2); zz <= Math.max(z1, z2); zz++) {
                level.getChunk(x >> 4, zz >> 4);
                for (int yy = Math.min(y1, y2); yy <= Math.max(y1, y2); yy++) {
                    level.setBlock(new BlockPos(x, yy, zz), state, 2);
                }
            }
        }
    }

    /** Shrine doctrine: paste centered, rotating about the middle. */
    private static void pasteAt(ServerLevel level, StructureTemplate template,
            int centerX, int bottomY, int centerZ, Rotation rotation) {
        var size = template.getSize();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.getChunk((centerX + dx * size.getX() / 2) >> 4,
                        (centerZ + dz * size.getZ() / 2) >> 4);
            }
        }
        BlockPos at = new BlockPos(centerX - size.getX() / 2, bottomY,
                centerZ - size.getZ() / 2);
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setRotation(rotation)
                .setRotationPivot(new BlockPos(size.getX() / 2, 0, size.getZ() / 2));
        template.placeInWorld(level, at, at, settings,
                net.minecraft.util.RandomSource.create(at.asLong()), 2);
    }

    /** Every chiseled bookshelf in a LOCAL box, in stable local order —
     *  the day-shelf sequence must read the same whichever way the crypt
     *  faces, so the sort runs on frame coordinates, not world ones. */
    private static java.util.List<BlockPos> scanShelvesL(ServerLevel level,
            int lx0, int y0, int lz0, int w, int h, int d) {
        BlockPos a = world(lx0, y0, lz0);
        BlockPos b = world(lx0 + w - 1, y0 + h - 1, lz0 + d - 1);
        var out = new java.util.ArrayList<BlockPos>();
        for (BlockPos p : BlockPos.betweenClosed(
                Math.min(a.getX(), b.getX()), y0, Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()), y0 + h - 1, Math.max(a.getZ(), b.getZ()))) {
            if (level.getBlockState(p).is(Blocks.CHISELED_BOOKSHELF)) {
                out.add(p.immutable());
            }
        }
        out.sort(java.util.Comparator.<BlockPos>comparingInt(Crypt::localX)
                .thenComparingInt(Crypt::localZ));
        return out;
    }

    /**
     * The corridor, tiled westward, always ending in the seal. Idempotent:
     * re-pasting existing tiles reproduces them exactly, and the corridor's
     * kept air erases the old seal as the spine grows past it.
     */
    private static void ensureSpine(ServerLevel level, int segments) {
        var manager = level.getServer().getStructureTemplateManager();
        var corridor = manager.get(Identifier.fromNamespaceAndPath(CharonsEcho.MOD_ID, "crypt_corridor_1"));
        var seal = manager.get(Identifier.fromNamespaceAndPath(CharonsEcho.MOD_ID, "crypt_seal_1"));
        if (corridor.isEmpty() || seal.isEmpty()) return;
        int tiles = 2 * segments + 1;
        int zc = spineLZ;
        for (int k = 0; k < tiles; k++) {
            int tileLx = -8 - 3 - 7 * k;
            // Exact footprint only — a margin here once re-entombed every
            // earlier hall's entrance as the spine grew.
            buryL(level, tileLx - 3, floorY - 2, zc - 3, tileLx + 3, floorY + 7, zc + 3);
            pasteAtL(level, corridor.get(), tileLx, floorY - 1, zc, Rotation.CLOCKWISE_90);
        }
        // Open the week room's far wall into the first tile.
        boxL(level, -7, floorY, zc - 1, -7, floorY + 2, zc + 1, Blocks.AIR);
        // The seal stands inside the last tile, facing back toward the room.
        int sealLx = -8 - 3 - 7 * (tiles - 1) - 1;
        pasteAtL(level, seal.get(), sealLx, floorY, zc, Rotation.COUNTERCLOCKWISE_90);
        sealSign(level, world(sealLx + 2, floorY, zc));
        // Re-pasted tiles carry the template's unbroken shell — every known
        // hall's doorway must be punched again, every time.
        for (BlockPos anchor : MONTHS.values()) {
            boolean north = localZ(anchor) < spineLZ;
            punchHallDoor(level, hallJunction(anchor, north), north);
        }
    }

    /** A hall's spine junction x, derived from its calendar anchor (the
     *  grid's row-0/column-0 cell sits 3 off the junction, doorway side). */
    private static int hallJunction(BlockPos anchor, boolean north) {
        return localX(anchor) + (north ? 3 : -3);
    }

    /** The doorway between the spine and a hall, at its junction. */
    private static void punchHallDoor(ServerLevel level, int lxj, boolean north) {
        int w1 = north ? spineLZ - 2 : spineLZ + 2;
        int w2 = north ? spineLZ - 4 : spineLZ + 4;
        boxL(level, lxj - 1, floorY, w1, lxj + 1, floorY + 2, w2, Blocks.AIR);
    }

    /**
     * The shelves FILL as players die: one visible book per soul fallen on
     * that shelf's day, up to the six slots a shelf can hold. Refreshed on
     * every burial and every minute (the week rolls over at midnight).
     */
    private static void sealSign(ServerLevel graveyard, BlockPos signPos) {
        int rot16 = switch (facing) {          // authored: readable from the room
            case WEST -> 4;
            case NORTH -> 8;
            case EAST -> 12;
            default -> 0;
        };
        graveyard.setBlock(signPos, Blocks.PALE_OAK_SIGN.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties
                        .BlockStateProperties.ROTATION_16, rot16), 2);
        if (graveyard.getBlockEntity(signPos) instanceof SignBlockEntity sign) {
            SignText text = com.charonsecho.Signs.text(Component.empty(),
                    Component.literal("The year's halls"),
                    Component.literal("lie sealed beyond.")).withGlowingText(true);
            sign.setText(text, SignTextSlot.FRONT);
            sign.setText(text, SignTextSlot.BACK);
            sign.setChanged();
        }
    }

    // ---------------------------------------------------------------- month halls

    /**
     * THE CRYPT GROWS WITH THE DEAD: the first death of any month breaks the
     * seal, extends the spine north, and carves that month's hall — rooms
     * alternating east and west, each with its month sign and a shelf that
     * opens the whole month's ledger. The seal retreats ahead of history.
     */
    private static void ensureMonthRooms(MinecraftServer server) {
        if (!built || spineX == Integer.MIN_VALUE) return;
        ServerLevel graveyard = server.getLevel(CharonsEcho.GRAVEYARD_DIM);
        if (graveyard == null) return;
        java.util.TreeSet<String> yms = new java.util.TreeSet<>();
        for (GraveManager.Grave g : GraveManager.all()) {
            if (g.epochMillis <= 0) continue;
            yms.add(Instant.ofEpochMilli(g.epochMillis).atZone(ZoneId.systemDefault())
                    .toLocalDate().format(DateTimeFormatter.ofPattern("yyyy-MM")));
        }
        for (String ym : yms) {
            if (!MONTHS.containsKey(ym)) {
                if (layout == 1) {
                    templateMonthHall(graveyard, ym, MONTHS.size());
                } else {
                    carveMonthHall(graveyard, ym, MONTHS.size());
                }
                save();
            }
        }
        // Idempotent: existing halls get their corridor sign (and lose the
        // old inside one) — signs belong OUTSIDE the door.
        if (layout == 1) {
            MONTHS.forEach((ym, shelf) -> templateHallSign(graveyard, ym, shelf));
        } else {
            MONTHS.forEach((ym, shelf) -> hallSign(graveyard, ym, shelf));
        }
    }

    /**
     * The hall's nameplate: a WALL SIGN in the spine corridor beside the
     * doorway — read the month before you enter, like a hallway of years.
     */
    private static void hallSign(ServerLevel graveyard, String ym, BlockPos shelf) {
        int side = shelf.getX() > spineX ? 1 : -1;
        int zRoom = shelf.getZ();
        // Sweep the legacy inside sign if one stands where the old carve put it.
        BlockPos oldSign = new BlockPos(spineX + side * 4, FLOOR_Y, zRoom);
        if (graveyard.getBlockState(oldSign).is(Blocks.PALE_OAK_SIGN)) {
            graveyard.setBlock(oldSign, Blocks.AIR.defaultBlockState(), 2);
        }
        BlockPos signPos = new BlockPos(spineX + side, FLOOR_Y + 2, zRoom + 2);
        if (!graveyard.getBlockState(signPos).is(Blocks.PALE_OAK_WALL_SIGN)) {
            graveyard.setBlock(signPos, Blocks.PALE_OAK_WALL_SIGN.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.state.properties
                            .BlockStateProperties.HORIZONTAL_FACING,
                            side > 0 ? net.minecraft.core.Direction.WEST
                                     : net.minecraft.core.Direction.EAST), 2);
        }
        if (graveyard.getBlockEntity(signPos) instanceof SignBlockEntity sign) {
            String label = LocalDate.parse(ym + "-01")
                    .format(DateTimeFormatter.ofPattern("MMMM yyyy"));
            SignText text = com.charonsecho.Signs.text(Component.empty(),
                    Component.literal("The Hall of"),
                    Component.literal(label)).withGlowingText(true);
            sign.setText(text, SignTextSlot.FRONT);
            sign.setText(text, SignTextSlot.BACK);
            sign.setChanged();
        }
    }

    private static void carveMonthHall(ServerLevel graveyard, String ym, int m) {
        BlockState wall = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
        BlockState floor = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        int cx = spineX;
        int side = (m % 2 == 0) ? 1 : -1;        // east first, then west
        int segment = m / 2;
        int zRoom = spineZ - 12 - segment * 12;  // this hall's spine junction

        // Extend the spine down past this hall (overwrites any old seal).
        for (int zz = spineZ - 1; zz >= zRoom - 5; zz--) {
            for (int dx = -2; dx <= 2; dx++) {
                graveyard.getChunk((cx + dx) >> 4, zz >> 4);
                boolean sideWall = dx == -2 || dx == 2;
                graveyard.setBlock(new BlockPos(cx + dx, FLOOR_Y - 1, zz), sideWall ? wall : floor, 2);
                for (int dy = 0; dy <= 3; dy++) {
                    graveyard.setBlock(new BlockPos(cx + dx, FLOOR_Y + dy, zz),
                            sideWall ? wall : air, 2);
                }
                graveyard.setBlock(new BlockPos(cx + dx, FLOOR_Y + 4, zz), wall, 2);
            }
            if ((zz & 3) == 0) {
                graveyard.setBlock(new BlockPos(cx - 1, FLOOR_Y + 3, zz),
                        Blocks.SOUL_LANTERN.defaultBlockState(), 2);
            }
        }
        // The seal, rebuilt at the new north end.
        int sealZ = zRoom - 6;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = 0; dy <= 3; dy++) {
                graveyard.setBlock(new BlockPos(cx + dx, FLOOR_Y + dy, sealZ),
                        Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), 2);
            }
        }
        sealSign(graveyard, new BlockPos(cx, FLOOR_Y, sealZ + 1));

        // The hall itself: 11x11 interior off the spine.
        int rx0 = side > 0 ? cx + 3 : cx - 13;
        int rx1 = side > 0 ? cx + 13 : cx - 3;
        int rz0 = zRoom - 5, rz1 = zRoom + 5;
        for (int x = rx0 - 1; x <= rx1 + 1; x++) {
            for (int zz = rz0 - 1; zz <= rz1 + 1; zz++) {
                graveyard.getChunk(x >> 4, zz >> 4);
                for (int yy = FLOOR_Y - 1; yy <= FLOOR_Y + 5; yy++) {
                    boolean shell = x < rx0 || x > rx1 || zz < rz0 || zz > rz1
                            || yy == FLOOR_Y - 1 || yy == FLOOR_Y + 5;
                    graveyard.setBlock(new BlockPos(x, yy, zz),
                            shell ? (yy == FLOOR_Y - 1 ? floor : wall) : air, 2);
                }
            }
        }
        // Doorway from the spine.
        int doorX = side > 0 ? cx + 2 : cx - 2;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dy = 0; dy <= 2; dy++) {
                graveyard.setBlock(new BlockPos(doorX, FLOOR_Y + dy, zRoom + dz), air, 2);
            }
        }
        // Lanterns, the month sign, and the hall's ledger shelf.
        for (int[] c : new int[][]{{rx0 + 1, rz0 + 1}, {rx1 - 1, rz0 + 1},
                {rx0 + 1, rz1 - 1}, {rx1 - 1, rz1 - 1}}) {
            graveyard.setBlock(new BlockPos(c[0], FLOOR_Y + 3, c[1]),
                    Blocks.SOUL_LANTERN.defaultBlockState(), 2);
        }
        BlockPos shelf = new BlockPos(side > 0 ? rx1 : rx0, FLOOR_Y + 1, zRoom);
        hallSign(graveyard, ym, shelf);
        graveyard.setBlock(shelf, Blocks.CHISELED_BOOKSHELF.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties
                        .BlockStateProperties.HORIZONTAL_FACING,
                        side > 0 ? net.minecraft.core.Direction.WEST
                                 : net.minecraft.core.Direction.EAST), 2);
        MONTHS.put(ym, shelf.immutable());
        System.out.println("[CharonsEcho] the crypt grows: the hall of " + ym + " opens");
    }

    /**
     * A hand-built month hall (crypt_room_1), pasted off the westward spine —
     * north and south alternating. The hall's ledger shelf is wherever the
     * builder put it; the mod finds it by scan.
     */
    private static void templateMonthHall(ServerLevel graveyard, String ym, int m) {
        var manager = graveyard.getServer().getStructureTemplateManager();
        var hall = manager.get(Identifier.fromNamespaceAndPath(CharonsEcho.MOD_ID, "crypt_room_1"));
        if (hall.isEmpty()) return;
        int s = m / 2;
        boolean north = (m % 2 == 0);
        int zc = spineLZ;
        ensureSpine(graveyard, s + 1);
        int lxj = -8 - 17 - 14 * s;            // this hall's spine junction
        int hallLz = north ? zc - 14 : zc + 14;
        buryL(graveyard, lxj - 10, floorY - 2, hallLz - 10, lxj + 10, floorY + 7, hallLz + 10);
        pasteAtL(graveyard, hall.get(), lxj, floorY - 1, hallLz,
                north ? Rotation.NONE : Rotation.CLOCKWISE_180);
        // Punch clean through: corridor shell AND the hall's face plane —
        // the arch should be open in the template, but a doorway is not a
        // thing to leave to luck.
        punchHallDoor(graveyard, lxj, north);
        // THE HALL IS A CALENDAR: a floor island of day-shelves in the
        // middle of the room, seven weekday columns wide, week rows deep,
        // aligned like the month's own page — blank corners where the month
        // doesn't reach. One shelf per day; click a day, read its dead.
        int side = north ? 1 : -1;             // rows read from the doorway
        var shelfFace = dirL(north ? net.minecraft.core.Direction.SOUTH
                : net.minecraft.core.Direction.NORTH);
        LocalDate first = LocalDate.parse(ym + "-01");
        int offset = first.getDayOfWeek().getValue() - 1;   // Monday = column 0
        int len = first.lengthOfMonth();
        for (int day = 1; day <= len; day++) {
            int idx = offset + day - 1;
            int c = idx % 7;
            int r = idx / 7;
            BlockPos cell = world(lxj + side * (c - 3), floorY, hallLz + side * (r - 3));
            graveyard.setBlock(cell, Blocks.CHISELED_BOOKSHELF.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.state.properties
                            .BlockStateProperties.HORIZONTAL_FACING, shelfFace), 2);
        }
        // The anchor is the calendar's (row 0, column 0) cell — every other
        // day derives from it, whichever way the crypt faces.
        MONTHS.put(ym, world(lxj - 3 * side, floorY, hallLz - 3 * side).immutable());
        templateHallSign(graveyard, ym, MONTHS.get(ym));
        System.out.println("[CharonsEcho] the crypt grows: the hall of " + ym
                + " opens, " + len + " days on its calendar");
    }

    /** The nameplate beside a template hall's junction, readable from the spine. */
    private static void templateHallSign(ServerLevel graveyard, String ym, BlockPos anchor) {
        boolean north = localZ(anchor) < spineLZ;
        int lxj = hallJunction(anchor, north);
        BlockPos signPos = world(lxj + 2, floorY + 2, spineLZ + (north ? -1 : 1));
        var signFace = dirL(north ? net.minecraft.core.Direction.SOUTH
                : net.minecraft.core.Direction.NORTH);
        if (!graveyard.getBlockState(signPos).is(Blocks.PALE_OAK_WALL_SIGN)) {
            graveyard.setBlock(signPos, Blocks.PALE_OAK_WALL_SIGN.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.state.properties
                            .BlockStateProperties.HORIZONTAL_FACING, signFace), 2);
        }
        if (graveyard.getBlockEntity(signPos) instanceof SignBlockEntity sign) {
            String label = LocalDate.parse(ym + "-01")
                    .format(DateTimeFormatter.ofPattern("MMMM yyyy"));
            SignText text = com.charonsecho.Signs.text(Component.empty(),
                    Component.literal("The Hall of"),
                    Component.literal(label)).withGlowingText(true);
            sign.setText(text, SignTextSlot.FRONT);
            sign.setText(text, SignTextSlot.BACK);
            sign.setChanged();
        }
    }

    /** The hall's shelf: the whole month's ledger, paged and searchable. */
    private static void openMonth(ServerPlayer player, String ym) {
        String label = LocalDate.parse(ym + "-01")
                .format(DateTimeFormatter.ofPattern("MMMM yyyy"));
        var fallen = new java.util.ArrayList<GraveManager.Grave>();
        for (GraveManager.Grave grave : GraveManager.all()) {
            if (grave.epochMillis <= 0) continue;
            String gm = Instant.ofEpochMilli(grave.epochMillis).atZone(ZoneId.systemDefault())
                    .toLocalDate().format(DateTimeFormatter.ofPattern("yyyy-MM"));
            if (!gm.equals(ym)) continue;
            fallen.add(grave);
        }
        fallen.sort((a, b) -> Long.compare(b.gameTime, a.gameTime));
        GraveUi.openList(player, "The Hall of " + label, fallen, null,
                "The hall waits.", 0, null);
    }

    public static void refreshShelves(MinecraftServer server) {
        if (!built) return;
        ServerLevel graveyard = server.getLevel(CharonsEcho.GRAVEYARD_DIM);
        if (graveyard == null) return;
        ensureMonthRooms(server);
        var slotProps = java.util.List.of(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.SLOT_0_OCCUPIED,
                net.minecraft.world.level.block.state.properties.BlockStateProperties.SLOT_1_OCCUPIED,
                net.minecraft.world.level.block.state.properties.BlockStateProperties.SLOT_2_OCCUPIED,
                net.minecraft.world.level.block.state.properties.BlockStateProperties.SLOT_3_OCCUPIED,
                net.minecraft.world.level.block.state.properties.BlockStateProperties.SLOT_4_OCCUPIED,
                net.minecraft.world.level.block.state.properties.BlockStateProperties.SLOT_5_OCCUPIED);
        // ONE walk of the graves buckets every shelf at once — the old way
        // walked the whole roll per day-shelf and again per month hall,
        // which is a heavy habit on a server with years of dead.
        LocalDate today = LocalDate.now();
        var dayCounts = new java.util.HashMap<LocalDate, Integer>();
        var monthCounts = new java.util.HashMap<String, Integer>();
        for (GraveManager.Grave g : GraveManager.all()) {
            if (g.epochMillis <= 0) continue;
            LocalDate day = Instant.ofEpochMilli(g.epochMillis)
                    .atZone(ZoneId.systemDefault()).toLocalDate();
            dayCounts.merge(day, 1, Integer::sum);
            monthCounts.merge(day.format(DateTimeFormatter.ofPattern("yyyy-MM")),
                    1, Integer::sum);
        }
        for (int i = 0; i < 7; i++) {
            if (SHELVES[i] == null) continue;
            graveyard.getChunk(SHELVES[i].getX() >> 4, SHELVES[i].getZ() >> 4);
            BlockState state = graveyard.getBlockState(SHELVES[i]);
            if (!state.is(Blocks.CHISELED_BOOKSHELF)) continue;
            int fallen = dayCounts.getOrDefault(today.minusDays(6 - i), 0);
            for (int s = 0; s < 6; s++) {
                state = state.setValue(slotProps.get(s), s < Math.min(fallen, 6));
            }
            graveyard.setBlock(SHELVES[i], state, 3);
        }
        // The month halls fill day by day: every calendar cell shows its
        // own day's weight in books. Legacy halls keep the month total on
        // their single shelf.
        MONTHS.forEach((ym, anchor) -> {
            graveyard.getChunk(anchor.getX() >> 4, anchor.getZ() >> 4);
            if (layout != 1) {
                BlockState state = graveyard.getBlockState(anchor);
                if (!state.is(Blocks.CHISELED_BOOKSHELF)) return;
                int fallen = monthCounts.getOrDefault(ym, 0);
                for (int s = 0; s < 6; s++) {
                    state = state.setValue(slotProps.get(s), s < Math.min(fallen, 6));
                }
                graveyard.setBlock(anchor, state, 3);
                return;
            }
            boolean north = localZ(anchor) < spineLZ;
            int side = north ? 1 : -1;
            LocalDate first = LocalDate.parse(ym + "-01");
            int offset = first.getDayOfWeek().getValue() - 1;
            for (int day = 1; day <= first.lengthOfMonth(); day++) {
                int idx2 = offset + day - 1;
                BlockPos cell = world(localX(anchor) + side * (idx2 % 7),
                        anchor.getY(), localZ(anchor) + side * (idx2 / 7));
                graveyard.getChunk(cell.getX() >> 4, cell.getZ() >> 4);
                BlockState state = graveyard.getBlockState(cell);
                if (!state.is(Blocks.CHISELED_BOOKSHELF)) continue;
                int fallen = dayCounts.getOrDefault(first.withDayOfMonth(day), 0);
                for (int s = 0; s < 6; s++) {
                    state = state.setValue(slotProps.get(s), s < Math.min(fallen, 6));
                }
                graveyard.setBlock(cell, state, 3);
            }
        });
    }

    // ---------------------------------------------------------------- the shelves

    /** Shelf i (west..east) holds the dead of (6-i) days ago; east is today. */
    private static void openDay(ServerPlayer player, int idx) {
        LocalDate day = LocalDate.now().minusDays(6 - idx);
        String label = day.format(DateTimeFormatter.ofPattern("MMM d, yyyy"));
        var fallen = new java.util.ArrayList<GraveManager.Grave>();
        for (GraveManager.Grave grave : GraveManager.all()) {
            if (grave.epochMillis <= 0) continue;
            LocalDate graveDay = Instant.ofEpochMilli(grave.epochMillis)
                    .atZone(ZoneId.systemDefault()).toLocalDate();
            if (!graveDay.equals(day)) continue;
            fallen.add(grave);
        }
        fallen.sort((a, b) -> Long.compare(b.gameTime, a.gameTime));
        player.level().playSound(null, player.blockPosition(),
                SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 0.8f, 0.7f);
        GraveUi.openList(player, "Fallen " + label, fallen, null,
                "No one fell this day.", 0, null);
    }

    // ---------------------------------------------------------------- persistence

    public static void load(MinecraftServer server) {
        built = false;
        layout = 0;
        floorY = FLOOR_Y;
        facing = net.minecraft.core.Direction.SOUTH;
        spineX = Integer.MIN_VALUE;
        MONTHS.clear();
        for (int i = 0; i < 7; i++) SHELVES[i] = null;
        file = server.getWorldPath(LevelResource.ROOT).resolve("charons_echo").resolve("crypt.dat");
        if (!CharonStorage.hasData(file)) return;
        try {
            CompoundTag root = CharonStorage.read(file);
            built = root.getBooleanOr("built", false);
            layout = root.getIntOr("layout", 0);
            floorY = root.getIntOr("floorY", FLOOR_Y);
            originX = root.getIntOr("originX", 0);
            originY = root.getIntOr("originY", 0);
            originZ = root.getIntOr("originZ", 0);
            spineLZ = root.getIntOr("spineLZ", 0);
            facing = switch (root.getStringOr("facing", "south")) {
                case "north" -> net.minecraft.core.Direction.NORTH;
                case "east" -> net.minecraft.core.Direction.EAST;
                case "west" -> net.minecraft.core.Direction.WEST;
                default -> net.minecraft.core.Direction.SOUTH;
            };
            // A template crypt saved without its frame can't be reasoned
            // about — let it rebuild from the church marker.
            if (layout == 1 && !root.getInt("originX").isPresent()) {
                layout = 0;
                built = false;
            }
            long[] shelves = root.getLongArray("shelves").orElse(new long[0]);
            for (int i = 0; i < Math.min(7, shelves.length); i++) {
                SHELVES[i] = BlockPos.of(shelves[i]);
            }
            spineX = root.getIntOr("spineX", Integer.MIN_VALUE);
            spineZ = root.getIntOr("spineZ", 0);
            for (net.minecraft.nbt.Tag t : root.getListOrEmpty("months")) {
                if (t instanceof CompoundTag c) {
                    MONTHS.put(c.getStringOr("ym", "?"), BlockPos.of(c.getLongOr("shelf", 0)));
                }
            }
            // Migration: crypts carved before the halls existed derive their
            // spine from the center day-shelf (it sits ON the spine axis).
            if (built && spineX == Integer.MIN_VALUE && SHELVES[3] != null) {
                spineX = SHELVES[3].getX();
                spineZ = SHELVES[3].getZ();
                save();
            }
        } catch (IOException e) {
            System.out.println("[CharonsEcho] failed to load crypt.dat: " + e);
        }
    }

    private static void save() {
        if (file == null) return;
        try {
            Files.createDirectories(file.getParent());
            CompoundTag root = new CompoundTag();
            root.putBoolean("built", built);
            root.putInt("layout", layout);
            root.putInt("floorY", floorY);
            root.putInt("originX", originX);
            root.putInt("originY", originY);
            root.putInt("originZ", originZ);
            root.putInt("spineLZ", spineLZ);
            root.putString("facing", facing.getSerializedName());
            long[] shelves = new long[7];
            for (int i = 0; i < 7; i++) {
                shelves[i] = SHELVES[i] == null ? 0 : SHELVES[i].asLong();
            }
            root.putLongArray("shelves", shelves);
            root.putInt("spineX", spineX);
            root.putInt("spineZ", spineZ);
            net.minecraft.nbt.ListTag months = new net.minecraft.nbt.ListTag();
            MONTHS.forEach((ym, shelf) -> {
                CompoundTag c = new CompoundTag();
                c.putString("ym", ym);
                c.putLong("shelf", shelf.asLong());
                months.add(c);
            });
            root.put("months", months);
            CharonStorage.write(file, root);
        } catch (IOException e) {
            System.out.println("[CharonsEcho] failed to save crypt.dat: " + e);
        }
    }
}
