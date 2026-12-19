package mcbot.platform.api.entity.spatial;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Partitions a complete snapshot into bounded groups and points without comparing every pair. */
public final class SpatialClustering {
    private static final int REPRESENTATIVE_CANDIDATES = 5;

    public static final class Sample {
        @InfoParam(ParamTag.IDENTITY)
        private final String id;
        @InfoParam(ParamTag.POSITION)
        private final double x;
        @InfoParam(ParamTag.POSITION)
        private final double y;
        @InfoParam(ParamTag.POSITION)
        private final double z;
        private final int partition;

        public Sample(@InfoParam(ParamTag.IDENTITY) String id,
                @InfoParam(ParamTag.POSITION) double x,
                @InfoParam(ParamTag.POSITION) double y, @InfoParam(ParamTag.POSITION) double z, int partition) {
            this.id = Objects.requireNonNull(id);
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
                throw new IllegalArgumentException("Spatial sample coordinates must be finite");
            this.x = x;
            this.y = y;
            this.z = z;
            this.partition = partition;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public String id() {
            return id;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public double x() {
            return x;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public double y() {
            return y;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public double z() {
            return z;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public int partition() {
            return partition;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        double coordinate(@InfoParam(ParamTag.DIRECTION) int axis) {
            return switch (axis) {
                case 0 -> x;
                case 1 -> y;
                default -> z;
            };
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        double distanceTo(@InfoParam(ParamTag.POSITION) double x, @InfoParam(ParamTag.POSITION) double y,
                @InfoParam(ParamTag.POSITION) double z) {
            double dx = this.x - x;
            double dy = this.y - y;
            double dz = this.z - z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    public static final class Point {
        @InfoParam(ParamTag.EVIDENCE)
        private final Sample representative;
        @InfoParam(ParamTag.PARTICIPANT)
        private final List<Sample> members;
        @InfoParam(ParamTag.RANGE)
        private final double coverageRadius;

        public Point(@InfoParam(ParamTag.EVIDENCE) Sample representative,
                @InfoParam(ParamTag.PARTICIPANT) List<Sample> members,
                @InfoParam(ParamTag.RANGE) double coverageRadius) {
            this.representative = Objects.requireNonNull(representative);
            this.members = List.copyOf(Objects.requireNonNull(members));
            this.coverageRadius = coverageRadius;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public Sample representative() {
            return representative;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public List<Sample> members() {
            return members;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public double coverageRadius() {
            return coverageRadius;
        }
    }

    public static final class Group {
        @InfoParam(ParamTag.COLLECTION)
        private final List<Point> points;

        public Group(@InfoParam(ParamTag.COLLECTION) List<Point> points) {
            this.points = List.copyOf(Objects.requireNonNull(points));
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public List<Point> points() {
            return points;
        }
    }

    public static final class Limits {
        @InfoParam(ParamTag.CONSTRAINT)
        private final int maxGroups;
        @InfoParam(ParamTag.CONSTRAINT)
        private final int maxPointsPerGroup;
        @InfoParam(ParamTag.CONSTRAINT)
        private final double minGroupGap;
        @InfoParam(ParamTag.CONSTRAINT)
        private final double minPointGain;

        public Limits(
                @InfoParam(ParamTag.CONSTRAINT) int maxGroups,
                @InfoParam(ParamTag.CONSTRAINT) int maxPointsPerGroup,
                @InfoParam(ParamTag.CONSTRAINT) double minGroupGap,
                @InfoParam(ParamTag.CONSTRAINT) double minPointGain) {
            if (maxGroups < 1) throw new IllegalArgumentException("Invalid spatial group limit");
            validateLimits(maxPointsPerGroup, minGroupGap, minPointGain);
            this.maxGroups = maxGroups;
            this.maxPointsPerGroup = maxPointsPerGroup;
            this.minGroupGap = minGroupGap;
            this.minPointGain = minPointGain;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public int maxGroups() {
            return maxGroups;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public int maxPointsPerGroup() {
            return maxPointsPerGroup;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public double minGroupGap() {
            return minGroupGap;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public double minPointGain() {
            return minPointGain;
        }
    }

    public static final class AdaptiveLimits {
        @InfoParam(ParamTag.CONSTRAINT)
        private final int maxPointsPerGroup;
        @InfoParam(ParamTag.CONSTRAINT)
        private final double minGroupGap;
        @InfoParam(ParamTag.CONSTRAINT)
        private final double minGroupGain;
        @InfoParam(ParamTag.CONSTRAINT)
        private final double minPointGain;

        public AdaptiveLimits(
                @InfoParam(ParamTag.CONSTRAINT) int maxPointsPerGroup,
                @InfoParam(ParamTag.CONSTRAINT) double minGroupGap,
                @InfoParam(ParamTag.CONSTRAINT) double minGroupGain,
                @InfoParam(ParamTag.CONSTRAINT) double minPointGain) {
            validateLimits(maxPointsPerGroup, minGroupGap, minPointGain);
            if (!Double.isFinite(minGroupGain) || minGroupGain < 0)
                throw new IllegalArgumentException("Invalid spatial group gain");
            this.maxPointsPerGroup = maxPointsPerGroup;
            this.minGroupGap = minGroupGap;
            this.minGroupGain = minGroupGain;
            this.minPointGain = minPointGain;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public int maxPointsPerGroup() {
            return maxPointsPerGroup;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public double minGroupGap() {
            return minGroupGap;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public double minGroupGain() {
            return minGroupGain;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        public double minPointGain() {
            return minPointGain;
        }
    }

    private static final class Cut {
        @InfoParam(ParamTag.DIRECTION)
        private final int axis;
        private final double boundary;
        @InfoParam(ParamTag.DISTANCE)
        private final double gap;
        @InfoParam(ParamTag.QUANTITY)
        private final int leftCount;

        Cut(@InfoParam(ParamTag.DIRECTION) int axis, double boundary,
                @InfoParam(ParamTag.DISTANCE) double gap, @InfoParam(ParamTag.QUANTITY) int leftCount) {
            this.axis = axis;
            this.boundary = boundary;
            this.gap = gap;
            this.leftCount = leftCount;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        int axis() {
            return axis;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        double boundary() {
            return boundary;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        double gap() {
            return gap;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        int leftCount() {
            return leftCount;
        }
    }

    private static final class Cuts {
        private final Cut median;
        private final Cut largest;
        private final double averageOtherGap;

        Cuts(Cut median, Cut largest, double averageOtherGap) {
            this.median = median;
            this.largest = largest;
            this.averageOtherGap = averageOtherGap;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        Cut median() {
            return median;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        Cut largest() {
            return largest;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        double averageOtherGap() {
            return averageOtherGap;
        }
    }

    private static final class Split {
        private final Region left;
        private final Region right;

        Split(Region left, Region right) {
            this.left = left;
            this.right = right;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        Region left() {
            return left;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        Region right() {
            return right;
        }
    }

    private static final class Choice {
        private final int point;
        private final Split split;
        @InfoParam(ParamTag.BENEFIT)
        private final double gain;

        Choice(int point, Split split, @InfoParam(ParamTag.BENEFIT) double gain) {
            this.point = point;
            this.split = split;
            this.gain = gain;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        int point() {
            return point;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        Split split() {
            return split;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        double gain() {
            return gain;
        }
    }

    private static final class GroupSplit {
        private final Split split;
        @InfoParam(ParamTag.BENEFIT)
        private final double gain;

        GroupSplit(Split split, @InfoParam(ParamTag.BENEFIT) double gain) {
            this.split = split;
            this.gain = gain;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        Split split() {
            return split;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        double gain() {
            return gain;
        }
    }

    private static final class Representative {
        @InfoParam(ParamTag.EVIDENCE)
        private final Sample sample;
        @InfoParam(ParamTag.FAILURE)
        private final double error;
        @InfoParam(ParamTag.RANGE)
        private final double radius;

        Representative(@InfoParam(ParamTag.EVIDENCE) Sample sample,
                @InfoParam(ParamTag.FAILURE) double error, @InfoParam(ParamTag.RANGE) double radius) {
            this.sample = sample;
            this.error = error;
            this.radius = radius;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
        Sample sample() {
            return sample;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        double error() {
            return error;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        double radius() {
            return radius;
        }
    }

    private SpatialClustering() {}

    /** Samples in different partitions are kept separate. Every sample appears in one returned point. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static List<Group> group(@InfoParam(ParamTag.EVIDENCE) List<Sample> samples,
            @InfoParam(ParamTag.CONSTRAINT) Limits limits) {
        var regions = sortedPartitions(samples);
        if (regions.size() > limits.maxGroups())
            throw new IllegalArgumentException("Not enough groups for all spatial partitions");
        while (regions.size() < limits.maxGroups()) {
            int next = -1;
            Cut strongest = null;
            for (int i = 0; i < regions.size(); i++) {
                var gap = regions.get(i).groupGap(limits.minGroupGap());
                if (gap != null && (strongest == null || gap.gap() > strongest.gap())) {
                    strongest = gap;
                    next = i;
                }
            }
            if (strongest == null) break;
            var split = regions.get(next).split(strongest);
            regions.set(next, split.left());
            regions.add(next + 1, split.right());
        }
        return refineGroups(regions, limits.maxPointsPerGroup(), limits.minPointGain());
    }

    /** Lets the group budget grow with sample count while keeping every sample in the snapshot. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static List<Group> group(@InfoParam(ParamTag.EVIDENCE) List<Sample> samples,
            @InfoParam(ParamTag.CONSTRAINT) AdaptiveLimits limits) {
        var regions = sortedPartitions(samples);
        // A logarithmic budget bounds the work even when every split peels off a small region.
        int groupBudget = Math.max(regions.size(), Integer.SIZE - Integer.numberOfLeadingZeros(samples.size()));
        while (regions.size() < groupBudget) {
            int next = -1;
            GroupSplit strongest = null;
            for (int i = 0; i < regions.size(); i++) {
                var split = regions.get(i).groupSplit(limits);
                if (split != null && (strongest == null || split.gain() > strongest.gain())) {
                    strongest = split;
                    next = i;
                }
            }
            if (strongest == null) break;
            var split = strongest.split();
            regions.set(next, split.left());
            regions.add(next + 1, split.right());
        }

        return refineGroups(regions, limits.maxPointsPerGroup(), limits.minPointGain());
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static void validateLimits(
            @InfoParam(ParamTag.CONSTRAINT) int maxPointsPerGroup,
            @InfoParam(ParamTag.CONSTRAINT) double minGroupGap,
            @InfoParam(ParamTag.CONSTRAINT) double minPointGain) {
        if (maxPointsPerGroup < 1 || !Double.isFinite(minGroupGap) || minGroupGap < 0
                || !Double.isFinite(minPointGain) || minPointGain < 0)
            throw new IllegalArgumentException("Invalid spatial clustering limits");
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static ArrayList<Region> sortedPartitions(@InfoParam(ParamTag.EVIDENCE) List<Sample> samples) {
        var partitions = new TreeMap<Integer, List<Sample>>();
        for (var sample : samples) partitions.computeIfAbsent(sample.partition(), key -> new ArrayList<>()).add(sample);
        var regions = new ArrayList<Region>(partitions.size());
        for (var partition : partitions.values()) regions.add(Region.sorted(partition));
        return regions;
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static List<Group> refineGroups(
            @InfoParam(ParamTag.COLLECTION) List<Region> regions,
            @InfoParam(ParamTag.CONSTRAINT) int maxPointsPerGroup,
            @InfoParam(ParamTag.CONSTRAINT) double minPointGain) {
        return regions.stream().map(region -> refine(region, maxPointsPerGroup, minPointGain)).toList();
    }

    /** Refines points within fixed member sets without splitting by group gap. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static List<Group> refineMemberGroups(
            @InfoParam(ParamTag.PARTICIPANT) List<Sample> members,
            @InfoParam(ParamTag.CONSTRAINT) AdaptiveLimits limits) {
        var partitions = new TreeMap<Integer, List<Sample>>();
        for (var sample : members) partitions.computeIfAbsent(sample.partition(), key -> new ArrayList<>()).add(sample);
        var groups = new ArrayList<Group>(partitions.size());
        for (var partition : partitions.values())
            groups.add(refine(Region.sorted(partition), limits.maxPointsPerGroup(), limits.minPointGain()));
        return groups;
    }

    /** Coalesces similar representatives within one group, preserving membership and exact coverage. */
    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    public static Group mergePoints(@InfoParam(ParamTag.GROUP) Group group, BiPredicate<Sample, Sample> similar) {
        if (group.points().size() < 2) return group;
        var merged = new ArrayList<List<Point>>();
        for (var point : group.points()) {
            var match = merged.stream().filter(points -> points.stream().allMatch(candidate ->
                    similar.test(point.representative(), candidate.representative()))).findFirst().orElse(null);
            if (match == null) merged.add(new ArrayList<>(List.of(point)));
            else match.add(point);
        }
        if (merged.size() == group.points().size()) return group;
        return new Group(merged.stream().map(SpatialClustering::combine).toList());
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static Point combine(@InfoParam(ParamTag.COLLECTION) List<Point> points) {
        if (points.size() == 1) return points.get(0);
        var representative = points.stream().max(Comparator.comparingInt(point -> point.members().size()))
                .orElseThrow().representative();
        var members = points.stream().flatMap(point -> point.members().stream()).toList();
        double radius = members.stream().mapToDouble(
                sample -> sample.distanceTo(representative.x(), representative.y(), representative.z())).max().orElseThrow();
        return new Point(representative, members, radius);
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static Group refine(Region root, @InfoParam(ParamTag.CONSTRAINT) int maxPoints,
            @InfoParam(ParamTag.CONSTRAINT) double minPointGain) {
        double minimumGain = minPointGain * Math.sqrt(root.size());
        var points = new ArrayList<>(List.of(root));
        while (points.size() < maxPoints) {
            Choice best = null;
            for (int point = 0; point < points.size(); point++) {
                var region = points.get(point);
                var split = region.bestSplit();
                if (split == null) continue;
                double gain = region.error() - split.left().error() - split.right().error();
                if (gain > minimumGain && (best == null || gain > best.gain()))
                    best = new Choice(point, split, gain);
            }
            if (best == null) break;
            var parent = points.set(best.point(), best.split().left());
            parent.bestSplit = null;
            points.add(best.point() + 1, best.split().right());
        }
        return new Group(points.stream().map(Region::point).toList());
    }

    private static final class Region {
        @InfoParam(ParamTag.COLLECTION)
        private final List<List<Sample>> axes;
        @InfoParam(ParamTag.EVIDENCE)
        private Representative representative;
        @InfoParam(ParamTag.COLLECTION)
        private List<Cuts> cuts;
        private Split bestSplit;
        private boolean splitEvaluated;
        private GroupSplit groupSplit;
        private boolean groupSplitEvaluated;

        private Region(@InfoParam(ParamTag.COLLECTION) List<List<Sample>> axes) { this.axes = axes; }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        static Region sorted(@InfoParam(ParamTag.EVIDENCE) List<Sample> samples) {
            var sorted = new ArrayList<List<Sample>>(3);
            for (int axis = 0; axis < 3; axis++) {
                int coordinate = axis;
                sorted.add(samples.stream().sorted(Comparator.comparingDouble((Sample p) -> p.coordinate(coordinate))
                        .thenComparing(Sample::id)).toList());
            }
            return new Region(sorted);
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        int size() { return axes.get(0).size(); }
        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        double error() { return representative().error(); }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        Point point() {
            var choice = representative();
            return new Point(choice.sample(), List.copyOf(axes.get(0)), choice.radius());
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        Cut groupGap(double minimumGap) {
            Cut strongest = null;
            for (var options : cuts()) {
                var gap = separableGap(options, minimumGap);
                if (gap != null && (strongest == null || gap.gap() > strongest.gap())) strongest = gap;
            }
            return strongest;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        private Cut separableGap(Cuts options, double minimumGap) {
            var gap = options.largest();
            if (gap == null || gap.leftCount() < 2 || size() - gap.leftCount() < 2
                    || gap.gap() < minimumGap || gap.gap() <= 2 * options.averageOtherGap()) return null;
            return gap;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        GroupSplit groupSplit(@InfoParam(ParamTag.CONSTRAINT) AdaptiveLimits limits) {
            if (groupSplitEvaluated) return groupSplit;
            groupSplitEvaluated = true;
            if (size() < 4) return null;
            for (var options : cuts()) {
                var gap = separableGap(options, limits.minGroupGap());
                if (gap != null) considerGroupSplit(split(gap), limits.minGroupGain());
            }
            if (error() / size() >= limits.minGroupGap()) {
                var diffuse = bestSplit();
                if (diffuse != null && diffuse.left().size() >= 2 && diffuse.right().size() >= 2)
                    considerGroupSplit(diffuse, limits.minGroupGain());
            }
            return groupSplit;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        private void considerGroupSplit(Split split, double minimumGain) {
            double gain = (error() - split.left().error() - split.right().error()) / Math.sqrt(size());
            if (gain > minimumGain && (groupSplit == null || gain > groupSplit.gain()))
                groupSplit = new GroupSplit(split, gain);
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        Split bestSplit() {
            if (splitEvaluated) return bestSplit;
            splitEvaluated = true;
            double bestError = error();
            for (var options : cuts()) {
                if (options.median() == null) continue;
                for (var cut : List.of(options.median(), options.largest())) {
                    var candidate = split(cut);
                    double error = candidate.left().error() + candidate.right().error();
                    if (error < bestError) {
                        bestError = error;
                        bestSplit = candidate;
                    }
                    if (options.median() == options.largest()) break;
                }
            }
            return bestSplit;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        Split split(Cut cut) {
            var left = new ArrayList<List<Sample>>(3);
            var right = new ArrayList<List<Sample>>(3);
            for (var axis : axes) {
                var a = new ArrayList<Sample>(cut.leftCount());
                var b = new ArrayList<Sample>(size() - cut.leftCount());
                for (var sample : axis) (sample.coordinate(cut.axis()) <= cut.boundary() ? a : b).add(sample);
                left.add(a);
                right.add(b);
            }
            return new Split(new Region(left), new Region(right));
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        private List<Cuts> cuts() {
            if (cuts != null) return cuts;
            cuts = new ArrayList<>(3);
            for (int axis = 0; axis < 3; axis++) {
                var ordered = axes.get(axis);
                Cut median = null;
                Cut largest = null;
                int distinctGaps = 0;
                for (int i = 1; i < ordered.size(); i++) {
                    double before = ordered.get(i - 1).coordinate(axis);
                    double gap = ordered.get(i).coordinate(axis) - before;
                    if (gap <= 0) continue;
                    distinctGaps++;
                    var cut = new Cut(axis, before, gap, i);
                    if (median == null || Math.abs(size() - 2 * i) < Math.abs(size() - 2 * median.leftCount()))
                        median = cut;
                    if (largest == null || gap > largest.gap()) largest = cut;
                }
                double span = ordered.get(ordered.size() - 1).coordinate(axis) - ordered.get(0).coordinate(axis);
                double otherGaps = distinctGaps > 1 ? (span - largest.gap()) / (distinctGaps - 1) : 0;
                cuts.add(new Cuts(median, largest, otherGaps));
            }
            return cuts;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        private Representative representative() {
            if (representative != null) return representative;
            double x = midpoint(0);
            double y = midpoint(1);
            double z = midpoint(2);
            var closest = new ArrayList<Sample>(REPRESENTATIVE_CANDIDATES);
            var order = Comparator.comparingDouble((Sample p) -> p.distanceTo(x, y, z)).thenComparing(Sample::id);
            for (var sample : axes.get(0)) {
                int index = Collections.binarySearch(closest, sample, order);
                if (index >= 0) continue;
                index = -index - 1;
                if (index >= REPRESENTATIVE_CANDIDATES || closest.stream().anyMatch(p -> samePosition(p, sample))) continue;
                closest.add(index, sample);
                if (closest.size() > REPRESENTATIVE_CANDIDATES) closest.remove(closest.size() - 1);
            }
            for (var candidate : closest) {
                double error = 0;
                double radius = 0;
                for (var member : axes.get(0)) {
                    double distance = member.distanceTo(candidate.x(), candidate.y(), candidate.z());
                    error += distance;
                    radius = Math.max(radius, distance);
                }
                if (representative == null || error < representative.error())
                    representative = new Representative(candidate, error, radius);
            }
            return representative;
        }

        @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
        private double midpoint(@InfoParam(ParamTag.DIRECTION) int axis) {
            var ordered = axes.get(axis);
            return (ordered.get((size() - 1) / 2).coordinate(axis) + ordered.get(size() / 2).coordinate(axis)) / 2;
        }
    }

    @InfoMethod({MethodTag.ENTITY, MethodTag.STATE})
    private static boolean samePosition(@InfoParam(ParamTag.EVIDENCE) Sample a,
            @InfoParam(ParamTag.EVIDENCE) Sample b) {
        return a.x() == b.x() && a.y() == b.y() && a.z() == b.z();
    }
}
