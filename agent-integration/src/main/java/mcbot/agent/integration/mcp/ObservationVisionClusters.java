package mcbot.agent.integration.mcp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import mcbot.attention.visual.encoding.VisionSceneGroups;
import mcbot.attention.visual.encoding.domain.VisionSceneGroup;
import mcbot.attention.visual.encoding.domain.VisionSceneMark;
import mcbot.common.domain.Coords;
import mcbot.common.domain.VecCoords;
import mcbot.platform.api.entity.EntityIdentity;
import mcbot.platform.api.entity.EntityKinematics;
import mcbot.platform.api.entity.EntityPlacement;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.EntitySnapshot;
import mcbot.platform.api.entity.entitySet.constant.EntitySetTrackingDefaults;
import mcbot.platform.api.entity.entitySet.domain.EntitySet;
import mcbot.platform.api.entity.spatial.entitySet.SpatialEntitySets;
import mcbot.platform.api.entity.spatial.entitySet.domain.SpatialEntitySetParam;
import mcbot.platform.api.entity.vision.domain.VisionCaptureMark;

/** Detached vision grouping via the platform entity-set cluster entry. */
final class ObservationVisionClusters {
    private ObservationVisionClusters() {}

    static List<VisionSceneGroup> clusterCaptureMarks(
            List<VisionCaptureMark> marks, Set<Integer> labeledNumbers) {
        if (marks == null || marks.isEmpty()) return List.of();
        var labeled = labeledNumbers == null ? Set.<Integer>of() : labeledNumbers;
        var snapshots = new ArrayList<EntitySnapshot>();
        for (var mark : marks) {
            if (mark.getNumber() == null || labeled.contains(mark.getNumber()) || mark.getEntity() == null) continue;
            var center = mark.getRenderedCenter();
            if (center == null) continue;
            snapshots.add(snapshot(mark.getEntity(), center, mark.getVelocity()));
        }
        return clusterSnapshots(snapshots);
    }

    static List<VisionSceneGroup> clusterSceneMarks(List<VisionSceneMark> marks, VisionSceneGroups.Selection selection) {
        if (marks == null || marks.isEmpty()) return List.of();
        Set<Integer> labeled = new HashSet<>();
        if (selection != null) {
            for (var mark : selection.individuals()) labeled.add(mark.getNumber());
        }
        var snapshots = new ArrayList<EntitySnapshot>();
        for (var mark : marks) {
            if (labeled.contains(mark.getNumber())) continue;
            snapshots.add(snapshot(placeholderRef(mark.getNumber()), mark.getCenterWorld(), mark.getVelocityWorld()));
        }
        return clusterSnapshots(snapshots);
    }

    private static List<VisionSceneGroup> clusterSnapshots(List<EntitySnapshot> snapshots) {
        if (snapshots.size() < 2) return List.of();
        var partition = SpatialEntitySets.partition(
                new SpatialEntitySetParam(snapshots, EntitySetTrackingDefaults.MIN_GROUP_GAP));
        var groups = new ArrayList<VisionSceneGroup>();
        for (EntitySet set : partition.getSets()) {
            if (set.memberCount() < 2) continue;
            groups.add(new VisionSceneGroup(set.profile().center(), set.memberCount()));
        }
        return List.copyOf(groups);
    }

    private static EntityRef placeholderRef(int number) {
        return new EntityRef(new java.util.UUID(0, number), "minecraft:overworld");
    }

    private static EntitySnapshot snapshot(EntityRef ref, VecCoords position, VecCoords velocity) {
        VecCoords vel = velocity == null ? VecCoords.of(0, 0, 0) : velocity;
        var block = new Coords((int) Math.floor(position.x()), (int) Math.floor(position.y()),
                (int) Math.floor(position.z()));
        var placement = new EntityPlacement(position, block, 0L, 0);
        var identity = new EntityIdentity(ref.uuid(), "vision", "minecraft:marker");
        var kinematics = new EntityKinematics(vel, true, false, false);
        return new EntitySnapshot(ref, true, placement, identity, kinematics, java.util.Optional.empty(),
                java.util.Optional.empty());
    }
}