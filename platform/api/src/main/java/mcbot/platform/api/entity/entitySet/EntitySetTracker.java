package mcbot.platform.api.entity.entitySet;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.constant.EntitySetTrackingDefaults;
import mcbot.platform.api.entity.entitySet.domain.EntitySet;
import mcbot.platform.api.entity.entitySet.domain.EntitySetPartitionResult;
import mcbot.platform.api.entity.entitySet.domain.EntitySetProfile;
import mcbot.platform.api.entity.entitySet.domain.EntitySetTrackingParam;

/**
 * Stateful damped tracking of {@link EntitySet} clusters per consumer instance.
 *
 * <p>Uses hysteresis join/leave radii and exponential smoothing on {@link EntitySetProfile}; cold start and orphan
 * re-cluster delegate to {@link EntitySetBootstrap}.
 */
public final class EntitySetTracker {
    @InfoParam(ParamTag.COLLECTION)
    private final Map<String, List<TrackedSet>> tracksByDimension = new HashMap<>();
    @InfoParam(ParamTag.IDENTITY)
    private final Map<UUID, Integer> lastAssignment = new HashMap<>();
    @InfoParam(ParamTag.TIMESTAMP)
    private int tick;
    private int nextTrackId;

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public EntitySetPartitionResult update(
            @InfoParam(ParamTag.GOAL) EntitySetTrackingParam config,
            @InfoParam(ParamTag.SUBJECT) List<EntitySnapshot> snapshots) {
        Objects.requireNonNull(config);
        Objects.requireNonNull(snapshots);
        config.validate();
        tick++;

        var byDimension = new LinkedHashMap<String, List<EntitySnapshot>>();
        var snapshotByUuid = new HashMap<UUID, EntitySnapshot>();
        for (var snapshot : snapshots) {
            byDimension.computeIfAbsent(snapshot.ref().dimensionKey(), ignored -> new ArrayList<>()).add(snapshot);
            snapshotByUuid.put(snapshot.ref().uuid(), snapshot);
        }

        for (var entry : byDimension.entrySet()) {
            String dimensionKey = entry.getKey();
            var dimensionSnapshots = entry.getValue();
            var tracks = tracksByDimension.computeIfAbsent(dimensionKey, ignored -> new ArrayList<>());
            if (tracks.isEmpty() && !dimensionSnapshots.isEmpty())
                seedFromBootstrap(config, dimensionKey, dimensionSnapshots, tracks);

            var pendingOrphans = new ArrayList<EntitySnapshot>();
            var assignment = new HashMap<Integer, Set<UUID>>();

            for (var track : tracks) assignment.put(track.id, new HashSet<>());

            for (var snapshot : dimensionSnapshots) {
                int assigned = assignTrack(config, tracks, snapshot);
                if (assigned >= 0) assignment.get(assigned).add(snapshot.ref().uuid());
                else pendingOrphans.add(snapshot);
            }

            absorbOrphans(config, tracks, pendingOrphans, assignment);

            if (shouldRecluster(config, pendingOrphans))
                reclusterOrphans(config, dimensionKey, pendingOrphans, tracks, assignment);

            for (var track : tracks)
                track.members = new HashSet<>(assignment.getOrDefault(track.id, Set.of()));
            tracks.removeIf(track -> track.members.isEmpty());

            for (var track : tracks) {
                var memberSnapshots = snapshotsFor(track.members, snapshotByUuid);
                var observed = EntityClusterMetrics.compute(memberSnapshots, config.getVelocityMinForDirection());
                track.profile = dampProfile(track.profile, observed, config.getDampingAlpha());
            }

            cleanupAssignments(tracks);
        }

        return emitResult(tracksByDimension, snapshotByUuid);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private void seedFromBootstrap(
            @InfoParam(ParamTag.GOAL) EntitySetTrackingParam config,
            @InfoParam(ParamTag.DIMENSION) String dimensionKey,
            @InfoParam(ParamTag.SUBJECT) List<EntitySnapshot> snapshots,
            @InfoParam(ParamTag.COLLECTION) List<TrackedSet> tracks) {
        var bootstrapped = EntitySetBootstrap.bootstrapCluster(config, snapshots, nextTrackId);
        for (var set : bootstrapped) {
            var tracked = new TrackedSet(set.index(), dimensionKey, set.profile(), new HashSet<>(memberUuids(set)));
            tracks.add(tracked);
            for (var uuid : tracked.members) lastAssignment.put(uuid, tracked.id);
            nextTrackId = Math.max(nextTrackId, set.index() + 1);
        }
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private int assignTrack(
            @InfoParam(ParamTag.GOAL) EntitySetTrackingParam config,
            @InfoParam(ParamTag.COLLECTION) List<TrackedSet> tracks,
            @InfoParam(ParamTag.EVIDENCE) EntitySnapshot snapshot) {
        UUID uuid = snapshot.ref().uuid();
        Integer previousId = lastAssignment.get(uuid);
        if (previousId != null) {
            TrackedSet previous = findTrack(tracks, previousId);
            if (previous != null && distance(snapshot, previous.profile.center()) <= config.getEpsLeave()) {
                lastAssignment.put(uuid, previousId);
                return previousId;
            }
        }
        TrackedSet nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (var track : tracks) {
            double distance = distance(snapshot, track.profile.center());
            if (distance <= config.getEpsJoin() && distance < nearestDistance) {
                nearestDistance = distance;
                nearest = track;
            }
        }
        if (nearest != null) {
            lastAssignment.put(uuid, nearest.id);
            return nearest.id;
        }
        return -1;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private void absorbOrphans(
            @InfoParam(ParamTag.GOAL) EntitySetTrackingParam config,
            @InfoParam(ParamTag.COLLECTION) List<TrackedSet> tracks,
            @InfoParam(ParamTag.SUBJECT) List<EntitySnapshot> orphans,
            @InfoParam(ParamTag.IDENTITY) Map<Integer, Set<UUID>> assignment) {
        var remaining = new ArrayList<EntitySnapshot>();
        for (var snapshot : orphans) {
            TrackedSet nearest = null;
            double nearestDistance = Double.POSITIVE_INFINITY;
            for (var track : tracks) {
                double distance = distance(snapshot, track.profile.center());
                if (distance <= config.getEpsJoin() && distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = track;
                }
            }
            if (nearest != null) {
                assignment.get(nearest.id).add(snapshot.ref().uuid());
                lastAssignment.put(snapshot.ref().uuid(), nearest.id);
            } else remaining.add(snapshot);
        }
        orphans.clear();
        orphans.addAll(remaining);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private boolean shouldRecluster(
            @InfoParam(ParamTag.GOAL) EntitySetTrackingParam config,
            @InfoParam(ParamTag.SUBJECT) List<EntitySnapshot> orphans) {
        if (orphans.size() < EntitySetTrackingDefaults.MIN_MEMBERS_NEW_CLUSTER) return false;
        if (config.getReclusterIntervalTicks() <= 0) return false;
        return tick % config.getReclusterIntervalTicks() == 0;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private void reclusterOrphans(
            @InfoParam(ParamTag.GOAL) EntitySetTrackingParam config,
            @InfoParam(ParamTag.DIMENSION) String dimensionKey,
            @InfoParam(ParamTag.SUBJECT) List<EntitySnapshot> orphans,
            @InfoParam(ParamTag.COLLECTION) List<TrackedSet> tracks,
            @InfoParam(ParamTag.IDENTITY) Map<Integer, Set<UUID>> assignment) {
        var bootstrapped = EntitySetBootstrap.bootstrapCluster(config, List.copyOf(orphans), nextTrackId);
        for (var set : bootstrapped) {
            var tracked = new TrackedSet(set.index(), dimensionKey, set.profile(), new HashSet<>(memberUuids(set)));
            tracks.add(tracked);
            assignment.put(tracked.id, new HashSet<>(tracked.members));
            for (var uuid : tracked.members) lastAssignment.put(uuid, tracked.id);
            nextTrackId = Math.max(nextTrackId, set.index() + 1);
        }
        orphans.clear();
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private void cleanupAssignments(@InfoParam(ParamTag.COLLECTION) List<TrackedSet> tracks) {
        var liveIds = new HashSet<Integer>();
        for (var track : tracks) liveIds.add(track.id);
        lastAssignment.entrySet().removeIf(entry -> !liveIds.contains(entry.getValue()));
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.EVENT})
    private EntitySetPartitionResult emitResult(
            @InfoParam(ParamTag.COLLECTION)
            Map<String, List<TrackedSet>> byDimension,
                    @InfoParam(ParamTag.IDENTITY) Map<UUID, EntitySnapshot> snapshotByUuid) {
        var allTracks = new ArrayList<TrackedSet>();
        for (var tracks : byDimension.values()) allTracks.addAll(tracks);
        allTracks.sort(Comparator.comparingInt(track -> track.id));

        var sets = new ArrayList<EntitySet>(allTracks.size());
        int memberCount = 0;
        for (var track : allTracks) {
            var refs = track.members.stream()
                    .map(uuid -> snapshotByUuid.get(uuid))
                    .filter(Objects::nonNull)
                    .map(EntitySnapshot::ref)
                    .toList();
            memberCount += refs.size();
            var memberSnapshots = snapshotsFor(track.members, snapshotByUuid);
            Optional<EntityRef> representative = representativeNearCenter(memberSnapshots, track.profile);
            var memberList = List.copyOf(refs);
            sets.add(new EntitySet(track.id, memberList, memberList.size(), representative, track.profile));
        }
        return new EntitySetPartitionResult(List.copyOf(sets), memberCount);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static Optional<EntityRef> representativeNearCenter(
            @InfoParam(ParamTag.PARTICIPANT) List<EntitySnapshot> members,
                    @InfoParam(ParamTag.EVIDENCE) EntitySetProfile profile) {
        if (members.isEmpty()) return Optional.empty();
        if (members.size() == 1) return Optional.of(members.get(0).ref());
        EntitySnapshot best = members.get(0);
        double bestDistance = distance(best, profile.center());
        for (int i = 1; i < members.size(); i++) {
            var candidate = members.get(i);
            double distance = distance(candidate, profile.center());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return Optional.of(best.ref());
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.OBSERVATION})
    private static List<EntitySnapshot> snapshotsFor(
            @InfoParam(ParamTag.PARTICIPANT) Set<UUID> members,
            @InfoParam(ParamTag.IDENTITY) Map<UUID, EntitySnapshot> byUuid) {
        var list = new ArrayList<EntitySnapshot>(members.size());
        for (var uuid : members) {
            var snapshot = byUuid.get(uuid);
            if (snapshot != null) list.add(snapshot);
        }
        return list;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static double distance(
            @InfoParam(ParamTag.EVIDENCE) EntitySnapshot snapshot,
            @InfoParam(ParamTag.POSITION) mcbot.common.domain.VecCoords center) {
        var position = snapshot.placement().position();
        double dx = position.x() - center.x();
        double dy = position.y() - center.y();
        double dz = position.z() - center.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static EntitySetProfile dampProfile(
            @InfoParam(ParamTag.PREVIOUS) EntitySetProfile previous,
            @InfoParam(ParamTag.EVIDENCE) EntitySetProfile observed, double alpha) {
        var center = EntityClusterMetrics.lerpCenter(previous.center(), observed.center(), alpha);
        double radius = EntityClusterMetrics.lerp(previous.radius(), observed.radius(), alpha);
        var direction = EntityClusterMetrics.dampDirection(previous.direction(), observed.direction(), alpha);
        double cohesion = EntityClusterMetrics.lerp(previous.cohesion(), observed.cohesion(), alpha);
        return new EntitySetProfile(center, radius, direction, cohesion);
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static TrackedSet findTrack(@InfoParam(ParamTag.COLLECTION) List<TrackedSet> tracks,
            @InfoParam(ParamTag.IDENTITY) int id) {
        for (var track : tracks) if (track.id == id) return track;
        return null;
    }

    @InfoMethod({MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static Set<UUID> memberUuids(@InfoParam(ParamTag.GROUP) EntitySet set) {
        var uuids = new HashSet<UUID>(set.members().size());
        for (var ref : set.members()) uuids.add(ref.uuid());
        return uuids;
    }

    private static final class TrackedSet {
        @InfoParam(ParamTag.IDENTITY)
        private final int id;
        @InfoParam(ParamTag.DIMENSION)
        private final String dimensionKey;
        @InfoParam(ParamTag.EVIDENCE)
        private EntitySetProfile profile;
        @InfoParam(ParamTag.PARTICIPANT)
        private Set<UUID> members;

        private TrackedSet(
                @InfoParam(ParamTag.IDENTITY) int id,
                @InfoParam(ParamTag.DIMENSION) String dimensionKey,
                @InfoParam(ParamTag.EVIDENCE) EntitySetProfile profile,
                @InfoParam(ParamTag.PARTICIPANT) Set<UUID> members) {
            this.id = id;
            this.dimensionKey = dimensionKey;
            this.profile = profile;
            this.members = members;
        }
    }
}