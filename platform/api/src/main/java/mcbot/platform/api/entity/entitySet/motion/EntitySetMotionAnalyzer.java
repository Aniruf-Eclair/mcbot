package mcbot.platform.api.entity.entitySet.motion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.EntityClusterMetrics;
import mcbot.platform.api.entity.entitySet.domain.EntitySetProfile;
import mcbot.platform.api.entity.entitySet.motion.constant.EntitySetMotionDefaults;
import mcbot.platform.api.entity.entitySet.motion.domain.EntitySetMotionDescriptor;
import mcbot.platform.api.entity.entitySet.motion.domain.EntitySetMotionDescriptor.EntitySetMotionDominantAxis;
import mcbot.platform.api.entity.entitySet.motion.domain.EntitySetMotionKind;
import mcbot.platform.api.entity.entitySet.motion.domain.EntitySetSpatialFootprint;

/** R0 heuristics for special entity-set motion patterns (not part of core {@link EntitySetProfile}). */
public final class EntitySetMotionAnalyzer {
    private EntitySetMotionAnalyzer() {}

    /**
     * Describes special motion for one track. Appends the set center to {@code history} each call.
     *
     * @param trackId stable id from {@link mcbot.platform.api.entity.entitySet.EntitySetTracker} / {@link
     *     mcbot.platform.api.entity.entitySet.domain.EntitySet#index}
     * @param profile when present, its center is used only if {@code memberSnapshots} is empty; otherwise
     *     observed center is recomputed from members
     */
    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static EntitySetMotionDescriptor describe(
            @InfoParam(ParamTag.SUBJECT) List<EntitySnapshot> memberSnapshots,
            int trackId,
            EntitySetMotionHistory history,
            @InfoParam(ParamTag.EVIDENCE) Optional<EntitySetProfile> profile) {
        Objects.requireNonNull(memberSnapshots);
        Objects.requireNonNull(history);
        Objects.requireNonNull(profile);

        VecCoords center = resolveCenter(memberSnapshots, profile);
        history.record(trackId, center);

        EntitySetSpatialFootprint footprint = footprintFrom(memberSnapshots);
        double headingDispersion = headingDispersion(memberSnapshots);
        EntitySetMotionDominantAxis dominantAxis = EntitySetMotionDominantAxis.NONE;

        EnumSet<EntitySetMotionKind> kinds = EnumSet.noneOf(EntitySetMotionKind.class);
        applyConfinedKinds(footprint, kinds);
        if (headingDispersion >= EntitySetMotionDefaults.HEADING_DISPERSION_THRESHOLD)
            kinds.add(EntitySetMotionKind.HETEROGENEOUS_HEADING);

        List<VecCoords> path = history.centers(trackId);
        if (path.size() >= EntitySetMotionDefaults.MIN_HISTORY_SAMPLES) {
            dominantAxis = dominantAxisFrom(path);
            if (isCyclic(path))
                kinds.add(EntitySetMotionKind.CYCLIC);
            if (isOscillating(path, dominantAxis))
                kinds.add(EntitySetMotionKind.OSCILLATING);
        }

        if (kinds.isEmpty()) kinds.add(EntitySetMotionKind.NONE);

        String notes = buildNotes(kinds);
        return new EntitySetMotionDescriptor(kinds, footprint, headingDispersion, dominantAxis, notes);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION})
    private static VecCoords resolveCenter(
            @InfoParam(ParamTag.PARTICIPANT) List<EntitySnapshot> members,
            @InfoParam(ParamTag.EVIDENCE) Optional<EntitySetProfile> profile) {
        if (!members.isEmpty())
            return EntityClusterMetrics.compute(
                            members, EntitySetMotionDefaults.VELOCITY_MIN_FOR_HEADING)
                    .center();
        return profile.map(EntitySetProfile::center)
                .orElse(VecCoords.of(0, 0, 0));
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static EntitySetSpatialFootprint footprintFrom(
            @InfoParam(ParamTag.PARTICIPANT) List<EntitySnapshot> members) {
        if (members.isEmpty())
            return new EntitySetSpatialFootprint(0, List.of(), false);

        Set<Coords> distinct = new HashSet<>();
        for (var snapshot : members) distinct.add(snapshot.placement().block());

        var blocks = new ArrayList<>(distinct);
        blocks.sort(Comparator.comparingInt(Coords::x)
                .thenComparingInt(Coords::y)
                .thenComparingInt(Coords::z));

        int count = blocks.size();
        boolean single = count == 1;
        return new EntitySetSpatialFootprint(count, List.copyOf(blocks), single);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.MOVEMENT, MethodTag.ASSESSMENT})
    private static void applyConfinedKinds(
            @InfoParam({ParamTag.AREA, ParamTag.EVIDENCE}) EntitySetSpatialFootprint footprint,
            @InfoParam(ParamTag.CATEGORY) EnumSet<EntitySetMotionKind> kinds) {
        if (footprint.confinedSingleBlock()) {
            kinds.add(EntitySetMotionKind.CONFINED_SINGLE_BLOCK);
            return;
        }
        if (footprint.distinctBlockCount() > 0
                && footprint.distinctBlockCount() <= EntitySetMotionDefaults.MAX_BLOCKS_CONFINED_MULTI)
            kinds.add(EntitySetMotionKind.CONFINED_MULTI_BLOCK);
    }

    /** Mean-resultant dispersion: {@code 1 - |Σ unit velocities| / n} over moving members. */
    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static double headingDispersion(@InfoParam(ParamTag.PARTICIPANT) List<EntitySnapshot> members) {
        double sumUx = 0;
        double sumUy = 0;
        double sumUz = 0;
        int n = 0;
        double minSpeed = EntitySetMotionDefaults.VELOCITY_MIN_FOR_HEADING;
        for (var snapshot : members) {
            var v = snapshot.kinematics().velocity();
            double speed = length3(v.x(), v.y(), v.z());
            if (speed < minSpeed) continue;
            sumUx += v.x() / speed;
            sumUy += v.y() / speed;
            sumUz += v.z() / speed;
            n++;
        }
        if (n == 0) return 0;
        double r = length3(sumUx, sumUy, sumUz) / n;
        return clamp01(1 - r);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static EntitySetMotionDominantAxis dominantAxisFrom(
            @InfoParam({ParamTag.TRAJECTORY, ParamTag.POSITION}) List<VecCoords> path) {
        if (path.size() < 2) return EntitySetMotionDominantAxis.NONE;
        double meanX = 0;
        double meanY = 0;
        double meanZ = 0;
        for (var p : path) {
            meanX += p.x();
            meanY += p.y();
            meanZ += p.z();
        }
        int n = path.size();
        meanX /= n;
        meanY /= n;
        meanZ /= n;

        double varX = 0;
        double varY = 0;
        double varZ = 0;
        for (var p : path) {
            varX += sq(p.x() - meanX);
            varY += sq(p.y() - meanY);
            varZ += sq(p.z() - meanZ);
        }

        double max = varX;
        EntitySetMotionDominantAxis axis = EntitySetMotionDominantAxis.X;
        if (varY > max) {
            max = varY;
            axis = EntitySetMotionDominantAxis.Y;
        }
        if (varZ > max) {
            axis = EntitySetMotionDominantAxis.Z;
        }
        double total = varX + varY + varZ;
        return total < 1e-6 ? EntitySetMotionDominantAxis.NONE : axis;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static boolean isCyclic(@InfoParam({ParamTag.TRAJECTORY, ParamTag.POSITION}) List<VecCoords> path) {
        double pathLength = 0;
        for (int i = 1; i < path.size(); i++) {
            var a = path.get(i - 1);
            var b = path.get(i);
            pathLength += length3(b.x() - a.x(), b.y() - a.y(), b.z() - a.z());
        }
        var first = path.get(0);
        var last = path.get(path.size() - 1);
        double net = length3(
                last.x() - first.x(), last.y() - first.y(), last.z() - first.z());
        double denom = Math.max(net, EntitySetMotionDefaults.netDisplacementEpsilon());
        return pathLength / denom >= EntitySetMotionDefaults.PATH_TO_NET_RATIO_CYCLIC_MIN;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static boolean isOscillating(
            @InfoParam({ParamTag.TRAJECTORY, ParamTag.POSITION}) List<VecCoords> path,
            @InfoParam(ParamTag.DIRECTION) EntitySetMotionDominantAxis axis) {
        if (axis == EntitySetMotionDominantAxis.NONE || path.size() < EntitySetMotionDefaults.MIN_HISTORY_SAMPLES)
            return false;

        double meanX = 0;
        double meanY = 0;
        double meanZ = 0;
        for (var p : path) {
            meanX += p.x();
            meanY += p.y();
            meanZ += p.z();
        }
        int n = path.size();
        meanX /= n;
        meanY /= n;
        meanZ /= n;
        double varX = 0;
        double varY = 0;
        double varZ = 0;
        for (var p : path) {
            varX += sq(p.x() - meanX);
            varY += sq(p.y() - meanY);
            varZ += sq(p.z() - meanZ);
        }
        double total = varX + varY + varZ;
        if (total < 1e-6) return false;

        double dominantShare = switch (axis) {
            case X -> varX / total;
            case Y -> varY / total;
            case Z -> varZ / total;
            case NONE -> 0;
        };
        if (dominantShare < EntitySetMotionDefaults.OSCILLATION_VARIANCE_DOMINANCE_MIN) return false;

        int flips = signFlipsOnAxis(path, axis);
        return flips >= EntitySetMotionDefaults.OSCILLATION_VELOCITY_SIGN_FLIP_MIN;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static int signFlipsOnAxis(
            @InfoParam({ParamTag.TRAJECTORY, ParamTag.POSITION}) List<VecCoords> path,
            @InfoParam(ParamTag.DIRECTION) EntitySetMotionDominantAxis axis) {
        int flips = 0;
        int previousSign = 0;
        for (int i = 1; i < path.size(); i++) {
            var a = path.get(i - 1);
            var b = path.get(i);
            double delta = switch (axis) {
                case X -> b.x() - a.x();
                case Y -> b.y() - a.y();
                case Z -> b.z() - a.z();
                case NONE -> 0;
            };
            int sign = signNonZero(delta);
            if (sign == 0) continue;
            if (previousSign != 0 && sign != previousSign) flips++;
            previousSign = sign;
        }
        return flips;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static String buildNotes(@InfoParam(ParamTag.CATEGORY) EnumSet<EntitySetMotionKind> kinds) {
        if (kinds.contains(EntitySetMotionKind.CYCLIC) || kinds.contains(EntitySetMotionKind.OSCILLATING))
            return "EntitySetProfile.direction may be misleading for cyclic or oscillating center motion; "
                    + "use EntitySetMotionDescriptor kinds and dominantAxis.";
        return "";
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static int signNonZero(double v) {
        if (v > 1e-4) return 1;
        if (v < -1e-4) return -1;
        return 0;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static double clamp01(double v) {
        if (v < 0) return 0;
        if (v > 1) return 1;
        return v;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static double sq(double v) {
        return v * v;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static double length3(@InfoParam(ParamTag.POSITION) double x,
            @InfoParam(ParamTag.POSITION) double y, @InfoParam(ParamTag.POSITION) double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }
}