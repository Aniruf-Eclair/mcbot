package mcbot.aniruf.perception.survey;

import static mcbot.aniruf.perception.survey.constant.SurveyLimits.BLOCK_ENTITY_MATERIALS;
import static mcbot.aniruf.perception.survey.enums.LandmarkKind.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import lombok.Value;
import mcbot.aniruf.perception.survey.domain.LandmarkSample;
import mcbot.aniruf.perception.survey.domain.SurroundingsView.Landmark;
import mcbot.aniruf.perception.survey.enums.LandmarkKind;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.block.BlockRef;

/** Components contain only inspected, same-material cells touching on a face. */
final class LandmarkGroups {
    private static final String LOGS = "minecraft:logs";
    private static final String LEAVES = "minecraft:leaves";
    private static final int[][] SIDES = {{1,0,0}, {-1,0,0}, {0,1,0}, {0,-1,0}, {0,0,1}, {0,0,-1}};

    private LandmarkGroups() {}

    @Value
    static class Group {
        @InfoParam(ParamTag.EVIDENCE)
        LandmarkSample front;
        @InfoParam(ParamTag.SUMMARY)
        Landmark landmark;
        @InfoParam(ParamTag.STATUS)
        boolean blockEntity;
    }

    @InfoMethod({MethodTag.STRUCTURE, MethodTag.ASSESSMENT})
    static List<Group> group(@InfoParam(ParamTag.EVIDENCE) List<LandmarkSample> samples,
            @InfoParam(ParamTag.EVIDENCE) Set<BlockRef> blockEntities) {
        var pending = new LinkedHashMap<Coords, LandmarkSample>();
        var leaves = new ArrayList<LandmarkSample>();
        for (var sample : samples) {
            pending.put(sample.getBlock().getRef().block(), sample);
            if (tagged(sample, LEAVES)) leaves.add(sample);
        }
        var groups = new ArrayList<Group>();
        for (var seed : samples) {
            if (pending.remove(seed.getBlock().getRef().block()) == null) continue;
            var cells = new ArrayList<LandmarkSample>();
            cells.add(seed);
            for (int i = 0; i < cells.size(); i++) {
                var pos = cells.get(i).getBlock().getRef().block();
                for (int[] step : SIDES) {
                    var next = new Coords(pos.x() + step[0], pos.y() + step[1], pos.z() + step[2]);
                    var cell = pending.get(next);
                    if (cell != null && seed.getBlock().getTypeKey().equals(cell.getBlock().getTypeKey())) {
                        cells.add(pending.remove(next));
                    }
                }
            }
            groups.add(describe(cells, leaves, blockEntities));
        }
        groups.sort(Comparator.comparingInt(LandmarkGroups::priority)
                .thenComparingDouble(group -> group.getLandmark().getDistance()));
        return groups;
    }

    /** A rear-only patch must not consume the first front place for its material. */
    @InfoMethod({MethodTag.STRUCTURE, MethodTag.ASSESSMENT})
    static List<Group> order(@InfoParam(ParamTag.GROUP) List<Group> groups,
            @InfoParam(ParamTag.CONSTRAINT) boolean frontOnly) {
        var materials = new HashSet<String>();
        var priority = new ArrayList<Group>(BLOCK_ENTITY_MATERIALS);
        var ordered = new ArrayList<Group>();
        var repeats = new ArrayList<Group>();
        for (var group : groups) {
            if (frontOnly && group.getFront() == null) continue;
            if (!materials.add(group.getLandmark().getTypeKey())) repeats.add(group);
            else if (group.isBlockEntity() && priority.size() < BLOCK_ENTITY_MATERIALS) priority.add(group);
            else ordered.add(group);
        }
        ordered.addAll(0, priority);
        ordered.addAll(repeats);
        return ordered;
    }

    @InfoMethod({MethodTag.STRUCTURE, MethodTag.ASSESSMENT})
    private static int priority(@InfoParam(ParamTag.GROUP) Group group) {
        var kind = group.getLandmark().getKind();
        if (kind == likely_tree) return 0;
        if (kind == unconfirmed_log) return 1;
        if (kind == foliage) return 2;
        return 3;
    }

    @InfoMethod({MethodTag.STRUCTURE, MethodTag.ASSESSMENT})
    private static Group describe(@InfoParam(ParamTag.GROUP) List<LandmarkSample> cells,
            @InfoParam(ParamTag.EVIDENCE) List<LandmarkSample> leaves,
            @InfoParam(ParamTag.EVIDENCE) Set<BlockRef> blockEntities) {
        cells.sort(Comparator.comparingDouble(sample -> sample.getHit().getDistance()));
        var nearest = cells.get(0);
        var front = cells.stream().filter(sample -> sample.getHit().isFront()).findFirst().orElse(null);
        LandmarkKind kind = null;
        String crown = null;
        for (var cell : cells) {
            if (tagged(cell, LEAVES) && kind == null) kind = foliage;
            if (!tagged(cell, LOGS)) continue;
            kind = unconfirmed_log;
            if (!"y".equals(cell.getBlock().getDetails().getProperties().get("axis"))) continue;
            crown = leavesAbove(cell.getBlock().getRef().block(), leaves);
            if (crown != null) {
                nearest = cell;
                kind = likely_tree;
                break;
            }
        }
        return new Group(front, new Landmark(nearest.getBlock().getTypeKey(), nearest.getHit().getDirection(),
                Math.round(nearest.getHit().getDistance() * 10) / 10d, cells.size(), kind, crown),
                blockEntities.contains(nearest.getHit().getRef()));
    }

    @InfoMethod({MethodTag.BLOCK, MethodTag.ASSESSMENT})
    private static boolean tagged(@InfoParam(ParamTag.EVIDENCE) LandmarkSample sample,
            @InfoParam(ParamTag.CATEGORY) String tag) {
        var details = sample.getBlock().getDetails();
        return details != null && details.getTags().contains(tag);
    }

    @InfoMethod({MethodTag.STRUCTURE, MethodTag.ASSESSMENT})
    private static String leavesAbove(@InfoParam(ParamTag.POSITION) Coords log,
            @InfoParam(ParamTag.EVIDENCE) List<LandmarkSample> leaves) {
        for (var leaf : leaves) {
            var p = leaf.getBlock().getRef().block();
            int dx = p.x() - log.x(), dy = p.y() - log.y(), dz = p.z() - log.z();
            if (dy > 0 && dx * dx + dy * dy + dz * dz <= 36) return leaf.getBlock().getTypeKey();
        }
        return null;
    }
}
