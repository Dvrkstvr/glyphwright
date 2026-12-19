// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.dvrkstvr.glyphwright.client;

import io.github.dvrkstvr.glyphwright.blueprint.ClientBlueprint;
import io.github.dvrkstvr.glyphwright.blueprint.DesignMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** What the crosshair is on in Design mode: the nearest ghost or real block. */
public final class DesignRaycast {
    /** @param ghost true if the hit is a ghost, false for a real block */
    public record Hit(BlockHitResult hit, boolean ghost) {}

    private DesignRaycast() {}

    private record Key(Vec3 eye, Vec3 dir, int version, long time, double reach) {}

    private static Key lastKey;
    private static Hit lastHit;

    /** Design mode aim, with Design reach. */
    public static @Nullable Hit pick(Player player, float partialTick) {
        return pick(player, partialTick, DesignMode.REACH);
    }

    /** The renderer, the outline and the HUD all ask every frame; work it out once per view. */
    public static @Nullable Hit pick(Player player, float partialTick, double reach) {
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 dir = player.getViewVector(partialTick);
        Key key = new Key(eye, dir, ClientBlueprint.version(), player.level().getGameTime(), reach);
        if (!key.equals(lastKey)) {
            lastHit = compute(player, eye, dir, reach);
            lastKey = key;
        }
        return lastHit;
    }

    private static @Nullable Hit compute(Player player, Vec3 eye, Vec3 dir, double reach) {
        BlockHitResult real = player.level().clip(new ClipContext(eye, eye.add(dir.scale(reach)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        double realDist = real.getType() == HitResult.Type.MISS ? reach : real.getLocation().distanceTo(eye);

        // Walk the grid cells along the ray (Amanatides & Woo) until a ghost or the real hit.
        int x = Mth.floor(eye.x), y = Mth.floor(eye.y), z = Mth.floor(eye.z);
        int sx = (int) Math.signum(dir.x), sy = (int) Math.signum(dir.y), sz = (int) Math.signum(dir.z);
        double dx = sx == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dir.x);
        double dy = sy == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dir.y);
        double dz = sz == 0 ? Double.POSITIVE_INFINITY : 1 / Math.abs(dir.z);
        double tx = sx == 0 ? Double.POSITIVE_INFINITY : (sx > 0 ? x + 1 - eye.x : eye.x - x) * dx;
        double ty = sy == 0 ? Double.POSITIVE_INFINITY : (sy > 0 ? y + 1 - eye.y : eye.y - y) * dy;
        double tz = sz == 0 ? Double.POSITIVE_INFINITY : (sz > 0 ? z + 1 - eye.z : eye.z - z) * dz;
        BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
        for (int i = 0; i < reach * 3 + 3; i++) {
            double t;
            Direction face;
            if (tx <= ty && tx <= tz) {
                t = tx;
                x += sx;
                tx += dx;
                face = sx > 0 ? Direction.WEST : Direction.EAST;
            } else if (ty <= tz) {
                t = ty;
                y += sy;
                ty += dy;
                face = sy > 0 ? Direction.DOWN : Direction.UP;
            } else {
                t = tz;
                z += sz;
                tz += dz;
                face = sz > 0 ? Direction.NORTH : Direction.SOUTH;
            }
            // The cell the eye starts in is skipped: you fly through ghosts, you don't click the one you're in.
            if (t >= realDist - 1e-4) break;
            cell.set(x, y, z);
            if (ClientBlueprint.get(cell) != null) {
                return new Hit(new BlockHitResult(eye.add(dir.scale(t)), face, cell.immutable(), false), true);
            }
        }
        return real.getType() == HitResult.Type.MISS ? null : new Hit(real, false);
    }
}
