package mcbot.platform.api.entity.spatial;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Connected components of samples linked when pairwise 3D distance is within a gap.
 * Uses a uniform spatial grid (cell size = maxGap) so each sample only compares neighbors
 * in the surrounding 3×3×3 cells — O(n·k) for typical density k, not O(n²) all-pairs.
 */
public final class EntityGroupConnectivity {
    private EntityGroupConnectivity() {}

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static List<List<SpatialClustering.Sample>> components(
            @InfoParam(ParamTag.EVIDENCE) Collection<SpatialClustering.Sample> samples,
            @InfoParam(ParamTag.CONSTRAINT) double maxGap) {
        if (samples.isEmpty()) return List.of();
        var list = samples instanceof List<SpatialClustering.Sample> ordered ? ordered : List.copyOf(samples);
        int n = list.size();
        if (n == 1) return List.of(List.of(list.get(0)));
        double maxGapSquared = maxGap * maxGap;
        var cells = bucket(list, maxGap);
        var parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        for (int i = 0; i < n; i++) {
            var left = list.get(i);
            int cx = cell(left.x(), maxGap);
            int cy = cell(left.y(), maxGap);
            int cz = cell(left.z(), maxGap);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        var neighbors = cells.get(pack(cx + dx, cy + dy, cz + dz));
                        if (neighbors == null) continue;
                        for (int j : neighbors) {
                            if (j <= i) continue;
                            var right = list.get(j);
                            double ddx = left.x() - right.x();
                            double ddy = left.y() - right.y();
                            double ddz = left.z() - right.z();
                            if (ddx * ddx + ddy * ddy + ddz * ddz <= maxGapSquared) union(parent, i, j);
                        }
                    }
                }
            }
        }
        var buckets = new HashMap<Integer, List<SpatialClustering.Sample>>();
        for (int i = 0; i < n; i++) buckets.computeIfAbsent(find(parent, i), key -> new ArrayList<>()).add(list.get(i));
        return List.copyOf(buckets.values());
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static Map<Long, List<Integer>> bucket(
            @InfoParam(ParamTag.COLLECTION) List<SpatialClustering.Sample> list, double cellSize) {
        var cells = new HashMap<Long, List<Integer>>();
        for (int i = 0; i < list.size(); i++) {
            var sample = list.get(i);
            long key = pack(cell(sample.x(), cellSize), cell(sample.y(), cellSize), cell(sample.z(), cellSize));
            cells.computeIfAbsent(key, ignored -> new ArrayList<>()).add(i);
        }
        return cells;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static int cell(double coordinate, double cellSize) {
        return (int) Math.floor(coordinate / cellSize);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static long pack(@InfoParam(ParamTag.POSITION) int x, @InfoParam(ParamTag.POSITION) int y,
            @InfoParam(ParamTag.POSITION) int z) {
        return ((long) x & 0x1FFFFFL) | (((long) y & 0x1FFFFFL) << 21) | (((long) z & 0x1FFFFFL) << 42);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static int find(@InfoParam(ParamTag.RELATION) int[] parent, int index) {
        int root = index;
        while (parent[root] != root) root = parent[root];
        while (parent[index] != index) {
            int next = parent[index];
            parent[index] = root;
            index = next;
        }
        return root;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static void union(@InfoParam(ParamTag.RELATION) int[] parent, int left, int right) {
        int leftRoot = find(parent, left);
        int rightRoot = find(parent, right);
        if (leftRoot != rightRoot) parent[rightRoot] = leftRoot;
    }
}