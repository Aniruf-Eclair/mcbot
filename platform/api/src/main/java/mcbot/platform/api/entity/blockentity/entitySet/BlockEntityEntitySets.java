package mcbot.platform.api.entity.blockentity.entitySet;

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
import mcbot.platform.api.entity.blockentity.BlockEntityRef;
import mcbot.platform.api.entity.blockentity.BlockEntitySnapshot;
import mcbot.platform.api.entity.blockentity.entitySet.domain.BlockEntityEntitySetParam;
import mcbot.platform.api.entity.blockentity.entitySet.domain.BlockEntitySet;
import mcbot.platform.api.entity.blockentity.entitySet.domain.BlockEntitySetPartitionResult;
import mcbot.platform.api.entity.spatial.EntityGroupConnectivity;
import mcbot.platform.api.entity.spatial.SpatialClustering;
import mcbot.platform.api.entity.spatial.entitySet.SpatialEntitySets;

/**
 * Partitions block entities by 3D distance between block centers (each cell center at {@code x+0.5}).
 *
 * <p>Different {@code dimensionKey} values are never merged into one component.
 */
public final class BlockEntityEntitySets {
    private BlockEntityEntitySets() {}

    @InfoMethod({MethodTag.BLOCK, MethodTag.ENTITY_GROUP, MethodTag.STATE})
    public static BlockEntitySetPartitionResult partition(@InfoParam(ParamTag.GOAL) BlockEntityEntitySetParam param) {
        Objects.requireNonNull(param);
        SpatialEntitySets.requireMaxGap(param.getMaxGap());
        var snapshots = param.getSnapshots();
        if (snapshots.isEmpty()) return new BlockEntitySetPartitionResult(List.of(), 0);

        var byDimension = new LinkedHashMap<String, List<BlockEntitySnapshot>>();
        for (var snapshot : snapshots)
            byDimension.computeIfAbsent(snapshot.ref().dimensionKey(), ignored -> new ArrayList<>()).add(snapshot);

        var sets = new ArrayList<BlockEntitySet>();
        int nextIndex = 0;
        int memberCount = 0;
        for (var dimensionSnapshots : byDimension.values()) {
            var idToRef = new HashMap<String, BlockEntityRef>();
            var samples = new ArrayList<SpatialClustering.Sample>();
            for (var snapshot : dimensionSnapshots) {
                var ref = snapshot.ref();
                String id = blockId(ref);
                idToRef.put(id, ref);
                var block = ref.block();
                samples.add(new SpatialClustering.Sample(
                        id, block.x() + 0.5, block.y() + 0.5, block.z() + 0.5, 0));
            }
            for (var component : EntityGroupConnectivity.components(samples, param.getMaxGap())) {
                var members = component.stream().map(sample -> idToRef.get(sample.id())).filter(Objects::nonNull).toList();
                memberCount += members.size();
                sets.add(new BlockEntitySet(nextIndex++, members, representativeForComponent(component, idToRef)));
            }
        }
        return new BlockEntitySetPartitionResult(List.copyOf(sets), memberCount);
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static String blockId(@InfoParam(ParamTag.REFERENCE) BlockEntityRef ref) {
        var block = ref.block();
        return ref.dimensionKey() + ':' + block.x() + ',' + block.y() + ',' + block.z();
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static Optional<BlockEntityRef> representativeForComponent(
            @InfoParam(ParamTag.COLLECTION)
            List<SpatialClustering.Sample> component,
                    @InfoParam(ParamTag.COLLECTION) Map<String, BlockEntityRef> idToRef) {
        if (component.isEmpty()) return Optional.empty();
        double cx = 0;
        double cy = 0;
        double cz = 0;
        for (var sample : component) {
            cx += sample.x();
            cy += sample.y();
            cz += sample.z();
        }
        double n = component.size();
        cx /= n;
        cy /= n;
        cz /= n;
        SpatialClustering.Sample best = component.get(0);
        double bestDistance = distance(best, cx, cy, cz);
        for (int i = 1; i < component.size(); i++) {
            var candidate = component.get(i);
            double dist = distance(candidate, cx, cy, cz);
            if (dist < bestDistance) {
                bestDistance = dist;
                best = candidate;
            }
        }
        return Optional.ofNullable(idToRef.get(best.id()));
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.ENTITY_GROUP, MethodTag.STATE})
    private static double distance(
            @InfoParam(ParamTag.EVIDENCE) SpatialClustering.Sample sample,
            @InfoParam(ParamTag.POSITION) double x,
            @InfoParam(ParamTag.POSITION) double y,
            @InfoParam(ParamTag.POSITION) double z) {
        double dx = sample.x() - x;
        double dy = sample.y() - y;
        double dz = sample.z() - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}