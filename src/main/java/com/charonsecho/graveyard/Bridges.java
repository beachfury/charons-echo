package com.charonsecho.graveyard;

import com.charonsecho.CharonConfig;
import com.charonsecho.CharonsEcho;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * River bridges, built by gravekeepers: place a CHISELED DEEPSLATE marker on
 * each bank with a wall sign reading "bridge" — the sign's face points across
 * the water — then run /charon bridge near one of them. The mod finds the
 * paired marker, measures the span, lays a bridge_end at each bank and tiles
 * bridge_mid between (fence-kit doctrine, but wet). The markers dissolve into
 * the abutments. Every river is a different width; the kit doesn't care.
 */
public final class Bridges {

    private Bridges() {}

    /** A found marker: the stone, and the way its sign points. */
    private record Marker(BlockPos pos, Direction facing) {}

    public static int build(ServerPlayer player) {
        ServerLevel level = (ServerLevel) player.level();
        if (level.dimension() != CharonsEcho.GRAVEYARD_DIM) {
            player.sendSystemMessage(Component.literal(
                    "Bridges are the Ferryman's business — raise them in Charon's Echo.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }
        Marker a = nearestMarker(level, player.blockPosition(), 12);
        if (a == null) {
            player.sendSystemMessage(Component.literal(
                    "No bridge stone nearby: place chiseled deepslate on the bank with a")
                    .withStyle(ChatFormatting.RED)
                    .append(Component.literal(" sign reading \"bridge\" facing across the water.")
                            .withStyle(ChatFormatting.RED)));
            return 0;
        }
        Direction dir = a.facing();
        // Search a wide CORRIDOR down the sign's line — nobody eyeballs two
        // stones onto the same axis across thirty blocks of river. The
        // commanding stone's sign defines the bridge line; the far stone may
        // stand off it and only contributes the span distance.
        Direction perp = dir.getClockWise();
        Marker b = null;
        int span = 0;
        int bestOff = Integer.MAX_VALUE;
        var seen = new java.util.ArrayList<String>();
        int max = CharonConfig.bridgeMaxSpan;
        for (int d = 3; d <= max; d++) {
            for (int lat = -16; lat <= 16; lat++) {
                for (int dy = -8; dy <= 8; dy++) {
                    BlockPos p = a.pos().relative(dir, d).relative(perp, lat).above(dy);
                    Direction f = markerFacing(level, p);
                    if (f == null) continue;
                    if (f == dir.getOpposite()) {
                        if (b == null || Math.abs(lat) < bestOff) {
                            b = new Marker(p, f);
                            span = d;
                            bestOff = Math.abs(lat);
                        }
                    } else {
                        seen.add(p.toShortString() + " (sign faces " + f
                                + ", needs " + dir.getOpposite() + ")");
                    }
                }
            }
            if (b != null) break;
        }
        if (b == null) {
            player.sendSystemMessage(Component.literal(
                    "No answering stone found. Your stone's sign points " + dir
                    + "; searched " + max + " out, 16 to each side, 8 up and down.")
                    .withStyle(ChatFormatting.RED));
            for (String s : seen) {
                player.sendSystemMessage(Component.literal("  found: " + s)
                        .withStyle(ChatFormatting.GRAY));
            }
            if (seen.isEmpty()) {
                player.sendSystemMessage(Component.literal(
                        "  (no bridge stones at all in that corridor — check the sign's"
                        + " direction, or the span may exceed bridge-max-span)")
                        .withStyle(ChatFormatting.GRAY));
            }
            return 0;
        }
        if (span < 14) {
            player.sendSystemMessage(Component.literal(
                    "The banks are only " + span + " apart — the dead can wade that.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }
        // The Styx must actually run between the stones. The deck rides at
        // the marker stones' own level — you step UP onto the bridge, not
        // down (field-tested: one lower reads as sunken).
        int deckY = Math.max(a.pos().getY(), b.pos().getY()) + 1;
        boolean water = false;
        for (int s = 4; s <= span - 4 && !water; s += 2) {
            BlockPos c = a.pos().relative(dir, s);
            for (int y = deckY - 1; y >= deckY - 12 && !water; y--) {
                water = !level.getFluidState(new BlockPos(c.getX(), y, c.getZ())).isEmpty();
            }
        }
        if (!water) {
            player.sendSystemMessage(Component.literal(
                    "The Styx does not run between these stones.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }

        var manager = level.getServer().getStructureTemplateManager();
        var mid = manager.get(Identifier.fromNamespaceAndPath(CharonsEcho.MOD_ID, "bridge_mid_1"));
        var end = manager.get(Identifier.fromNamespaceAndPath(CharonsEcho.MOD_ID, "bridge_end_1"));
        if (mid.isEmpty() || end.isEmpty()) {
            player.sendSystemMessage(Component.literal(
                    "The bridge kit is missing from this build.").withStyle(ChatFormatting.RED));
            return 0;
        }

        // Templates are authored spanning +X. Rotate that onto the sign's line.
        Rotation toward = switch (dir) {
            case EAST -> Rotation.NONE;
            case SOUTH -> Rotation.CLOCKWISE_90;
            case WEST -> Rotation.CLOCKWISE_180;
            default -> Rotation.COUNTERCLOCKWISE_90;
        };
        Rotation back = toward.getRotated(Rotation.CLOCKWISE_180);

        // Mids first (they may overrun the far zone), then both ends overwrite
        // the seams with their abutment mass. Mid deck is layer 1 of its
        // template; end deck is layer 2 (one below-grade footing course).
        int mids = 0;
        for (int s = 7; s <= span - 8; s += 6) {
            paste(level, mid.get(), a.pos().relative(dir, s + 3), deckY - 1, toward);
            mids++;
        }
        paste(level, end.get(), a.pos().relative(dir, 3), deckY - 2, toward);
        paste(level, end.get(), a.pos().relative(dir, span - 3), deckY - 2, back);

        // The stones have served: dissolve whatever the abutments left of them.
        for (Marker m : new Marker[]{a, b}) {
            clearMarker(level, m);
        }
        level.playSound(null, a.pos(), SoundEvents.BELL_RESONATE, SoundSource.AMBIENT, 1.0f, 0.6f);
        player.sendSystemMessage(Component.literal(
                "The river is spanned: " + span + " blocks, " + mids
                + " arches between the banks.").withStyle(ChatFormatting.DARK_PURPLE));
        return 1;
    }

    /** Shrine doctrine: paste centered on the line, rotating about the middle. */
    private static void paste(ServerLevel level, StructureTemplate template,
            BlockPos center, int bottomY, Rotation rotation) {
        var size = template.getSize();
        BlockPos at = new BlockPos(center.getX() - size.getX() / 2, bottomY,
                center.getZ() - size.getZ() / 2);
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setRotation(rotation)
                .setRotationPivot(new BlockPos(size.getX() / 2, 0, size.getZ() / 2));
        template.placeInWorld(level, at, at, settings,
                RandomSource.create(center.asLong()), 2);
    }

    /** The nearest bridge stone within reach, or null. */
    private static Marker nearestMarker(ServerLevel level, BlockPos near, int r) {
        Marker best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(near.offset(-r, -4, -r), near.offset(r, 4, r))) {
            Direction f = markerFacing(level, p);
            if (f != null) {
                double d = p.distSqr(near);
                if (d < bestD) {
                    bestD = d;
                    best = new Marker(p.immutable(), f);
                }
            }
        }
        return best;
    }

    /** Chiseled deepslate wearing a "bridge" wall sign → the sign's facing. */
    private static Direction markerFacing(ServerLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).is(Blocks.CHISELED_DEEPSLATE)) return null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos sp = pos.relative(d);
            BlockState state = level.getBlockState(sp);
            if (!(state.getBlock() instanceof WallSignBlock)) continue;
            if (state.getValue(BlockStateProperties.HORIZONTAL_FACING) != d) continue;
            if (level.getBlockEntity(sp) instanceof SignBlockEntity sign) {
                for (Component line : sign.getText(SignTextSlot.FRONT).getMessages(false)) {
                    if (line.getString().trim().toLowerCase(java.util.Locale.ROOT)
                            .contains("bridge")) {
                        return d;
                    }
                }
            }
        }
        return null;
    }

    private static void clearMarker(ServerLevel level, Marker m) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos sp = m.pos().relative(d);
            if (level.getBlockState(sp).getBlock() instanceof WallSignBlock) {
                level.setBlock(sp, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        if (level.getBlockState(m.pos()).is(Blocks.CHISELED_DEEPSLATE)) {
            level.setBlock(m.pos(), Blocks.AIR.defaultBlockState(), 2);
        }
    }
}
