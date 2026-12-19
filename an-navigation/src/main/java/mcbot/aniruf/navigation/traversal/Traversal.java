package mcbot.aniruf.navigation.traversal;

import static mcbot.aniruf.navigation.constant.NavigationLimits.*;
import static mcbot.aniruf.navigation.traversal.enums.Movement.*;
import static mcbot.aniruf.navigation.traversal.enums.Obstruction.*;

import java.util.EnumSet;
import java.util.Set;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;
import mcbot.aniruf.navigation.clearance.Clearance;
import mcbot.aniruf.navigation.terrain.domain.TerrainSnapshot;
import mcbot.aniruf.navigation.traversal.enums.Movement;
import mcbot.aniruf.navigation.traversal.enums.Obstruction;

/** Directed transitions between verified standing surfaces. No gap jumps or mid-air turns. */
public final class Traversal {
    private final Clearance clearance;
    @InfoParam(ParamTag.CONSTRAINT)
    private final int maxDrop;
    @InfoParam(ParamTag.OBSTRUCTION)
    private final EnumSet<Obstruction> blocked = EnumSet.noneOf(Obstruction.class);
    private Obstruction lastObstruction;

    public Traversal(@InfoParam(ParamTag.EVIDENCE) TerrainSnapshot terrain) {
        clearance = new Clearance(terrain);
        maxDrop = terrain.getBounds().getMaxDrop();
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Set<Obstruction> blocked() {
        return Set.copyOf(blocked);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Obstruction lastObstruction() {
        return lastObstruction;
    }

    /** Flat links may span several cells. Vertical changes are restricted to neighbours. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    public Movement between(@InfoParam({ParamTag.ORIGIN, ParamTag.POSITION}) Vec3d from,
            @InfoParam({ParamTag.DESTINATION, ParamTag.POSITION}) Vec3d to) {
        double rise = to.y() - from.y();
        if (Math.abs(rise) <= EPSILON) return checked(WALK, clearance.walk(from, to));
        if (Math.abs(from.x() - to.x()) > 1 + EPSILON || Math.abs(from.z() - to.z()) > 1 + EPSILON) {
            Movement slope = continuousSlope(from, to, rise);
            if (slope != null) return slope;
            return checked(null, UNSUPPORTED);
        }
        return adjacentVertical(from, to, rise);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private Movement adjacentVertical(Vec3d from, Vec3d to, double rise) {
        if (rise > JUMP_HEIGHT + EPSILON) return checked(null, TOO_HIGH);
        if (-rise > Math.max(STEP_HEIGHT, maxDrop) + EPSILON) return checked(null, TOO_FAR_DOWN);
        Movement mode = rise > STEP_HEIGHT + EPSILON ? JUMP : rise > 0 ? STEP_UP
                : -rise > STEP_HEIGHT + EPSILON ? DROP : STEP_DOWN;
        double level = mode == JUMP ? from.y() + JUMP_APEX : Math.max(from.y(), to.y());
        Vec3d lifted = level == from.y() ? from : new Vec3d(from.x(), level, from.z());
        Vec3d across = level == to.y() ? to : new Vec3d(to.x(), level, to.z());
        if (lifted != from) {
            var up = clearance.sweep(from, lifted);
            if (up != null) return checked(null, up == BLOCK_CLEARANCE ? HEADROOM : up);
        }
        var horizontal = clearance.sweep(lifted, across);
        if (horizontal != null) return checked(null, horizontal);
        return checked(mode, across == to ? null : clearance.sweep(across, to));
    }

    /**
     * A straight multi-cell tread of uniform {@link Movement#STEP_UP} or {@link Movement#STEP_DOWN}
     * when every one-block tread exists, direction stays axis-aligned, and clearance holds.
     */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private Movement continuousSlope(Vec3d from, Vec3d to, double rise) {
        double dx = to.x() - from.x(), dz = to.z() - from.z();
        if (dx != 0 && dz != 0) return null;
        int steps = (int) Math.round(Math.max(Math.abs(dx), Math.abs(dz)));
        if (steps <= 1) return null;
        Movement mode = rise > EPSILON ? STEP_UP : rise < -EPSILON ? STEP_DOWN : null;
        if (mode == null) return null;
        double risePerStep = rise / steps;
        if (mode == STEP_UP && risePerStep > STEP_HEIGHT + EPSILON) return null;
        if (mode == STEP_DOWN && -risePerStep > STEP_HEIGHT + EPSILON) return null;
        double sx = dx / steps, sz = dz / steps, sy = rise / steps;
        Vec3d at = from;
        for (int i = 1; i <= steps; i++) {
            Vec3d next = i == steps ? to : new Vec3d(from.x() + sx * i, from.y() + sy * i, from.z() + sz * i);
            Movement tread = adjacentVertical(at, next, next.y() - at.y());
            if (tread != mode) return null;
            at = next;
        }
        return checked(mode, null);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private Movement checked(@InfoParam(ParamTag.CATEGORY) Movement movement,
            @InfoParam(ParamTag.OBSTRUCTION) Obstruction obstruction) {
        lastObstruction = obstruction;
        if (obstruction == null) return movement;
        blocked.add(obstruction);
        return null;
    }
}