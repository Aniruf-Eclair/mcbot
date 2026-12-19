package mcbot.platform.api.entity.entitySet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.domain.EntitySet;
import mcbot.platform.api.entity.entitySet.domain.EntitySetPartitionResult;
import mcbot.platform.api.entity.entitySet.domain.EntitySetProfile;
import mcbot.platform.api.entity.entitySet.domain.EntitySetTrackingParam;
import mcbot.platform.api.entity.spatial.EntitySpatialSamples;
import mcbot.platform.api.entity.spatial.SpatialClustering;
import mcbot.platform.api.entity.spatial.entitySet.domain.SpatialEntitySetParam;
import mcbot.platform.api.entity.entitySet.constant.EntitySetTrackingDefaults;

/**
 * Stateless cold partition: {@link SpatialClustering} dense piles → {@link EntitySet} with {@link EntitySetProfile}.
 */
public final class EntitySetBootstrap {
    private EntitySetBootstrap() {}

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static EntitySetPartitionResult bootstrap(@InfoParam(ParamTag.GOAL) SpatialEntitySetParam param) {
        Objects.requireNonNull(param);
        var limits = EntitySetTrackingDefaults.adaptiveLimits(
                param.getMaxPointsPerGroup(),
                resolveMinGroupGap(param),
                param.getMinGroupGain(),
                param.getMinPointGain());
        double velocityMin = param.getVelocityMinForDirection() != null
                ? param.getVelocityMinForDirection()
                : EntitySetTrackingDefaults.VELOCITY_MIN_FOR_DIRECTION;
        return bootstrapSnapshots(param.getSnapshots(), limits, velocityMin, 0);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static List<EntitySet> bootstrapCluster(
            @InfoParam(ParamTag.GOAL) EntitySetTrackingParam config,
                    @InfoParam(ParamTag.SUBJECT) List<EntitySnapshot> snapshots, int startIndex) {
        Objects.requireNonNull(config);
        config.validate();
        var partition = bootstrapSnapshots(snapshots, config.adaptiveLimits(), config.getVelocityMinForDirection(), startIndex);
        return partition.getSets();
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static EntitySetPartitionResult bootstrapSnapshots(
            @InfoParam(ParamTag.SUBJECT) List<EntitySnapshot> snapshots,
            @InfoParam(ParamTag.CONSTRAINT) SpatialClustering.AdaptiveLimits limits,
            @InfoParam(ParamTag.DIRECTION) double velocityMinForDirection,
            int startIndex) {
        if (snapshots.isEmpty()) return new EntitySetPartitionResult(List.of(), 0);

        var byDimension = new LinkedHashMap<String, List<EntitySnapshot>>();
        for (var snapshot : snapshots)
            byDimension.computeIfAbsent(snapshot.ref().dimensionKey(), ignored -> new ArrayList<>()).add(snapshot);

        var sets = new ArrayList<EntitySet>();
        int nextIndex = startIndex;
        int memberCount = 0;
        for (var dimensionSnapshots : byDimension.values()) {
            var built = buildSetsForDimension(dimensionSnapshots, limits, velocityMinForDirection, nextIndex);
            sets.addAll(built.sets());
            memberCount += built.memberCount();
            nextIndex += built.sets().size();
        }
        return new EntitySetPartitionResult(List.copyOf(sets), memberCount);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static DimensionBuild buildSetsForDimension(
            @InfoParam(ParamTag.SUBJECT) List<EntitySnapshot> dimensionSnapshots,
            @InfoParam(ParamTag.CONSTRAINT) SpatialClustering.AdaptiveLimits limits,
            @InfoParam(ParamTag.DIRECTION) double velocityMinForDirection,
            int startIndex) {
        var uuidToRef = new HashMap<String, EntityRef>();
        var uuidToSnapshot = new HashMap<String, EntitySnapshot>();
        var samples = new ArrayList<SpatialClustering.Sample>();
        for (var snapshot : dimensionSnapshots) {
            String id = snapshot.ref().uuid().toString();
            uuidToRef.put(id, snapshot.ref());
            uuidToSnapshot.put(id, snapshot);
            samples.add(EntitySpatialSamples.fromSnapshot(snapshot, 0));
        }
        var groups = SpatialClustering.group(samples, limits);
        var sets = new ArrayList<EntitySet>();
        int nextIndex = startIndex;
        int memberCount = 0;
        for (var group : groups) {
            for (var point : group.points()) {
                var memberSnapshots = new ArrayList<EntitySnapshot>(point.members().size());
                var members = new ArrayList<EntityRef>(point.members().size());
                for (var sample : point.members()) {
                    var ref = uuidToRef.get(sample.id());
                    var snap = uuidToSnapshot.get(sample.id());
                    if (ref == null || snap == null) continue;
                    members.add(ref);
                    memberSnapshots.add(snap);
                }
                if (members.isEmpty()) continue;
                memberCount += members.size();
                EntitySetProfile profile = EntityClusterMetrics.compute(memberSnapshots, velocityMinForDirection);
                Optional<EntityRef> representative =
                        Optional.ofNullable(uuidToRef.get(point.representative().id()));
                var memberList = List.copyOf(members);
                sets.add(new EntitySet(nextIndex++, memberList, memberList.size(), representative, profile));
            }
        }
        return new DimensionBuild(sets, memberCount);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION})
    private static Double resolveMinGroupGap(@InfoParam(ParamTag.GOAL) SpatialEntitySetParam param) {
        if (param.getMinGroupGap() != null) return param.getMinGroupGap();
        if (param.getMaxGap() > 0) return param.getMaxGap();
        return null;
    }

    private record DimensionBuild(@InfoParam(ParamTag.COLLECTION) List<EntitySet> sets,
            @InfoParam(ParamTag.QUANTITY) int memberCount) {}

}