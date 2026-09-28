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
            String month = idx < 0 ? monthOfShelf(hit.getBlockPos()) : null;
            if (idx < 0 && month == null) return InteractionResult.PASS;
            if (!(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
            if (idx >= 0) {
                openDay(sp, idx);
            } else {
                openMonth(sp, month);
            }
            return InteractionResult.SUCCESS;
        });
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

        BlockState floor = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
        int cx = marker.getX();
        int mz = marker.getZ();
        int my = marker.getY();

        // ---- the hand-built crypt: the barrow portal stands AT THE TOP,
        //      in the church where the lodestone marked it, and the same
        //      stairwell unit chains down, four blocks a flight, until the
        //      crypt floor lies below the waterline. ----
        var manager = server.getStructureTemplateManager();
        var vestibule = manager.get(Identifier.fromNamespaceAndPath(CharonsEcho.MOD_ID, "crypt_stairwell_1"));
        var weekRoom = manager.get(Identifier.fromNamespaceAndPath(CharonsEcho.MOD_ID, "crypt_week_1"));
        if (vestibule.isEmpty() || weekRoom.isEmpty()) {
            System.out.println("[CharonsEcho] crypt kit missing — crypt not built");
            return;
        }
        // The chain: whole stairwell units from the lodestone's level down
        // past the waterline. Each unit's flights carry you down FOUR — in
        // at feet-level template y6, off the last stair at y2 — so the
        // chain steps four per unit. Start it at y200 and it simply grows;
        // the lodestone only marks where it begins.
        int units = Math.max(1, (int) Math.ceil((my - FLOOR_Y) / 4.0));
        floorY = my - 4 * units;

        // Entomb every older digging first — legacy carves and earlier
        // layouts alike get sealed in the rock before the new crypt forms.
        bury(graveyard, cx - 64, floorY - 2, mz - 160, cx + 20, Math.min(my - 1, 52), mz - 8);

        for (int k = 0; k < units; k++) {
            int grade = my - 4 * k;            // this unit's entrance feet-level
            int centerZ = mz - 3 - 7 * k;
            // Seal the earth around this unit — but never above the church
            // floor, where the top units stand in the open.
            bury(graveyard, cx - 3, grade - 7, centerZ - 3,
                    cx + 3, Math.min(grade + 8, my - 1), centerZ + 3);
            pasteAt(graveyard, vestibule.get(), cx, grade - 6, centerZ, Rotation.NONE);
            // Solid ground under any of the template's floor openings.
            box(graveyard, cx - 3, grade - 7, centerZ - 3, cx + 3, grade - 7, centerZ + 3,
                    floor.getBlock());
        }

        // ---- the week room past the last unit's arch. ----
        int lastNorth = mz - 6 - 7 * (units - 1);
        int zc = lastNorth - 8;                // the spine's z line (room center)
        bury(graveyard, cx - 7, floorY - 2, zc - 7, cx + 7, floorY + 7, zc + 7);
        pasteAt(graveyard, weekRoom.get(), cx, floorY - 1, zc, Rotation.NONE);

        // Every junction, punched only after every paste is down — a later
        // unit's shell would re-seal an earlier unit's doorway. The passage
        // is door-width: the next unit's south face carries its own frame
        // pillars, and off the last stair (feet at grade - 4) you step
        // straight through onto the next entrance landing at the same level.
        for (int k = 0; k < units; k++) {
            int grade = my - 4 * k;
            int centerZ = mz - 3 - 7 * k;
            box(graveyard, cx, grade - 4, centerZ - 4, cx, grade - 2, centerZ - 3,
                    Blocks.AIR);
        }
        // Open the room's south wall to the last landing.
        box(graveyard, cx - 1, floorY, zc + 7, cx + 1, floorY + 2, zc + 8, Blocks.AIR);
        // The seven day-shelves are wherever the builder put them.
        var found = scanShelves(graveyard, cx - 7, floorY - 1, zc - 7, 15, 8, 15);
        for (int i = 0; i < 7; i++) {
            SHELVES[i] = i < found.size() ? found.get(i) : null;
        }
        if (found.size() != 7) {
            System.out.println("[CharonsEcho] crypt week room has " + found.size()
                    + " shelves (expected 7)");
        }
        // The sealed spine runs WEST now (the north wall belongs to the
        // day-shelves); halls will alternate north and south of it.
        spineX = cx - 8;                       // the corridor's east face
        spineZ = zc;                           // the passage's z line
        layout = 1;
        ensureSpine(graveyard, 0);
        built = true;
        save();
        refreshShelves(server);
        System.out.println("[CharonsEcho] the crypt is built from the kit: week room at "
                + cx + "," + floorY + "," + zc + " with " + found.size() + " day-shelves");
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

    /** Every chiseled bookshelf in a box, in stable west-to-east order. */
    private static java.util.List<BlockPos> scanShelves(ServerLevel level,
            int x0, int y0, int z0, int w, int h, int d) {
        var out = new java.util.ArrayList<BlockPos>();
        for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x0 + w - 1, y0 + h - 1, z0 + d - 1)) {
            if (level.getBlockState(p).is(Blocks.CHISELED_BOOKSHELF)) {
                out.add(p.immutable());
            }
        }
        out.sort(java.util.Comparator.<BlockPos>comparingInt(BlockPos::getX)
                .thenComparingInt(BlockPos::getZ));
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
        int zc = spineZ;
        for (int k = 0; k < tiles; k++) {
            int tileCx = spineX - 3 - 7 * k;
            // Exact footprint only — a margin here once re-entombed every
            // earlier hall's entrance as the spine grew.
            bury(level, tileCx - 3, floorY - 2, zc - 3, tileCx + 3, floorY + 7, zc + 3);
            pasteAt(level, corridor.get(), tileCx, floorY - 1, zc, Rotation.CLOCKWISE_90);
        }
        // Open the week room's west wall into the first tile.
        box(level, spineX + 1, floorY, zc - 1, spineX + 1, floorY + 2, zc + 1, Blocks.AIR);
        // The seal stands inside the last tile, facing back east.
        int sealCx = spineX - 3 - 7 * (tiles - 1) - 1;
        pasteAt(level, seal.get(), sealCx, floorY, zc, Rotation.COUNTERCLOCKWISE_90);
        sealSign(level, new BlockPos(sealCx + 2, floorY, zc));
        // Re-pasted tiles carry the template's unbroken shell — every known
        // hall's doorway must be punched again, every time.
        for (BlockPos shelf : MONTHS.values()) {
            punchHallDoor(level, shelf);
        }
    }

    /** The doorway between the spine and a hall, derived from its shelf. */
    private static void punchHallDoor(ServerLevel level, BlockPos shelf) {
        int xj = shelf.getX();
        boolean north = shelf.getZ() < spineZ;
        int w1 = north ? spineZ - 2 : spineZ + 2;
        int w2 = north ? spineZ - 4 : spineZ + 4;
        box(level, xj - 1, floorY, Math.min(w1, w2),
                xj + 1, floorY + 2, Math.max(w1, w2), Blocks.AIR);
    }

    /**
     * The shelves FILL as players die: one visible book per soul fallen on
     * that shelf's day, up to the six slots a shelf can hold. Refreshed on
     * every burial and every minute (the week rolls over at midnight).
     */
    private static void sealSign(ServerLevel graveyard, BlockPos signPos) {
        graveyard.setBlock(signPos, Blocks.PALE_OAK_SIGN.defaultBlockState(), 2);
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
        int zc = spineZ;
        ensureSpine(graveyard, s + 1);
        int xj = spineX - 17 - 14 * s;         // this hall's spine junction
        int hallCz = north ? zc - 14 : zc + 14;
        bury(graveyard, xj - 10, floorY - 2, hallCz - 10, xj + 10, floorY + 7, hallCz + 10);
        pasteAt(graveyard, hall.get(), xj, floorY - 1, hallCz,
                north ? Rotation.NONE : Rotation.CLOCKWISE_180);
        // Punch clean through: corridor shell AND the hall's face plane —
        // the arch should be open in the template, but a doorway is not a
        // thing to leave to luck.
        punchHallDoor(graveyard, new BlockPos(xj, floorY + 1, north ? zc - 23 : zc + 23));
        // The month's ledger shelf: found, not computed.
        var shelves = scanShelves(graveyard, xj - 10, floorY - 1,
                north ? zc - 24 : zc + 4, 21, 8, 21);
        BlockPos shelf = shelves.isEmpty()
                ? new BlockPos(xj, floorY + 1, north ? zc - 23 : zc + 23)
                : shelves.get(0);
        if (shelves.isEmpty()) {
            graveyard.setBlock(shelf, Blocks.CHISELED_BOOKSHELF.defaultBlockState(), 2);
        }
        MONTHS.put(ym, shelf.immutable());
        templateHallSign(graveyard, ym, shelf);
        System.out.println("[CharonsEcho] the crypt grows: the hall of " + ym + " opens");
    }

    /** The nameplate beside a template hall's junction, readable from the spine. */
    private static void templateHallSign(ServerLevel graveyard, String ym, BlockPos shelf) {
        int xj = shelf.getX();
        boolean north = shelf.getZ() < spineZ;
        BlockPos signPos = new BlockPos(xj + 2, floorY + 2, spineZ + (north ? -1 : 1));
        var facing = north ? net.minecraft.core.Direction.SOUTH : net.minecraft.core.Direction.NORTH;
        if (!graveyard.getBlockState(signPos).is(Blocks.PALE_OAK_WALL_SIGN)) {
            graveyard.setBlock(signPos, Blocks.PALE_OAK_WALL_SIGN.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.state.properties
                            .BlockStateProperties.HORIZONTAL_FACING, facing), 2);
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
        // The month halls' shelves fill the same way — a month's weight in books.
        MONTHS.forEach((ym, shelfPos) -> {
            graveyard.getChunk(shelfPos.getX() >> 4, shelfPos.getZ() >> 4);
            BlockState state = graveyard.getBlockState(shelfPos);
            if (!state.is(Blocks.CHISELED_BOOKSHELF)) return;
            int fallen = monthCounts.getOrDefault(ym, 0);
            for (int s = 0; s < 6; s++) {
                state = state.setValue(slotProps.get(s), s < Math.min(fallen, 6));
            }
            graveyard.setBlock(shelfPos, state, 3);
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
