package mcbot.aniruf.perception.scene;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import mcbot.aniruf.perception.block.domain.BlockView;
import mcbot.aniruf.perception.enums.Visibility;
import mcbot.aniruf.perception.group.GroupQuery;
import mcbot.aniruf.perception.scene.domain.SceneBlockView;
import mcbot.aniruf.perception.scene.domain.SceneEntityView;
import mcbot.aniruf.perception.scene.domain.SceneResult;
import mcbot.aniruf.perception.scene.domain.SceneSnapshot;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;
import mcbot.platform.api.entity.EntityRef;
import mcbot.platform.api.entity.vision.domain.VisionBlockHit;
import mcbot.platform.api.entity.vision.domain.VisionEntityHit;
import mcbot.platform.api.world.terrain.enums.TerrainStatus;

/** Linear merge by dimension-aware identity. A missing visual hit never disproves a spatial hit. */
final class SceneMerge {
    private SceneMerge() {}

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    static SceneResult merge(@InfoParam(ParamTag.EVIDENCE) SceneSnapshot sample) {
        var groups = sample.getGroupSamples() == null ? null : GroupQuery.analyze(sample.getGroupSamples());
        return new SceneResult(sample.getVisible(), sample.getNearby(), sample.getBlock(), sample.getDrop(),
                groups, sample.getEnvironment(), entities(sample), blocks(sample));
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static List<SceneEntityView> entities(@InfoParam(ParamTag.EVIDENCE) SceneSnapshot sample) {
        var hits = new LinkedHashMap<EntityRef, VisionEntityHit>();
        var nearby = new LinkedHashSet<EntityRef>();
        var items = new HashSet<EntityRef>();
        if (sample.getVisible() != null) {
            for (var hit : sample.getVisible().getObservation().entityHits()) hits.putIfAbsent(hit.entity(), hit);
        }
        if (sample.getNearby() != null) {
            for (var entry : sample.getNearby().getEntities()) nearby.add(entry.getLocation().getEntity());
        }
        if (sample.getDrop() != null) {
            for (var drop : sample.getDrop().getDrops()) {
                var ref = drop.getLocation().getEntity();
                items.add(ref);
                nearby.add(ref);
            }
        }
        var window = sample.getGroupSamples();
        if (window != null) {
            for (var entry : window.get(window.size() - 1).getEntities()) nearby.add(entry.getLocation().getEntity());
        }
        var refs = new LinkedHashSet<>(hits.keySet());
        refs.addAll(nearby);
        return refs.stream().map(ref -> new SceneEntityView(ref, nearby.contains(ref), items.contains(ref),
                hits.containsKey(ref) ? Visibility.VISIBLE
                        : sample.isScannedEntities() ? Visibility.NOT_OBSERVED : Visibility.NOT_REQUESTED,
                hits.get(ref))).toList();
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static List<SceneBlockView> blocks(@InfoParam(ParamTag.EVIDENCE) SceneSnapshot sample) {
        var hits = new LinkedHashMap<BlockRef, VisionBlockHit>();
        var inspected = new LinkedHashMap<BlockRef, BlockView>();
        if (sample.getVisible() != null) {
            for (var hit : sample.getVisible().getObservation().blockHits()) hits.putIfAbsent(hit.getBlock(), hit);
        }
        var environment = sample.getEnvironment();
        if (environment != null) {
            for (var cell : List.of(environment.getBelowFeet(), environment.getFeet(),
                    environment.getHead(), environment.getOverhead())) {
                inspected.put(cell.getRef(), cell);
            }
        }
        var target = sample.getBlock();
        if (target != null) inspected.put(target.getBlock().getRef(), target.getBlock());
        var refs = new LinkedHashSet<>(hits.keySet());
        refs.addAll(inspected.keySet());
        return refs.stream().map(ref -> {
            var cell = inspected.get(ref);
            var fieldHit = hits.get(ref);
            boolean targeted = target != null && target.getBlock().getRef().equals(ref);
            var probe = targeted ? target.getHit() : null;
            Visibility visibility;
            if (fieldHit != null || probe != null) visibility = Visibility.VISIBLE;
            else if (cell.getStatus() != TerrainStatus.LOADED) visibility = Visibility.UNKNOWN_TERRAIN;
            else if (sample.isScannedBlocks() || targeted && target.getVisibility() == Visibility.NOT_OBSERVED) {
                visibility = Visibility.NOT_OBSERVED;
            } else visibility = Visibility.NOT_REQUESTED;
            return new SceneBlockView(ref, cell, visibility, fieldHit, probe);
        }).toList();
    }
}
