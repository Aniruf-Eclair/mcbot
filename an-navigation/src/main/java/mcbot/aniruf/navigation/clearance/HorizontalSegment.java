package mcbot.aniruf.navigation.clearance;

import static mcbot.aniruf.navigation.constant.NavigationLimits.EPSILON;

import java.util.Arrays;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Box3d;
import mcbot.common.spatial.Vec3d;

/** Clip a centre segment against obstacle volumes or top faces. Reused throughout a search. */
final class HorizontalSegment {
    @InfoParam(ParamTag.ORIGIN)
    private Vec3d from;
    @InfoParam(ParamTag.DESTINATION)
    private Vec3d to;
    private double enter;
    private double leave;
    private double[] intervals = new double[16];
    private int count;
    private boolean origin;
    private boolean destination;

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    void reset(@InfoParam(ParamTag.ORIGIN) Vec3d from, @InfoParam(ParamTag.DESTINATION) Vec3d to) {
        this.from = from;
        this.to = to;
        count = 0;
        origin = destination = false;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    boolean clips(@InfoParam(ParamTag.AREA) Box3d box,
            @InfoParam(ParamTag.RANGE) double halfX, @InfoParam(ParamTag.RANGE) double halfZ) {
        enter = 0;
        leave = 1;
        return clip(from.x(), to.x() - from.x(), box.minX() - halfX, box.maxX() + halfX)
                && clip(from.z(), to.z() - from.z(), box.minZ() - halfZ, box.maxZ() + halfZ);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private boolean clip(@InfoParam(ParamTag.ORIGIN) double origin, @InfoParam(ParamTag.DELTA) double delta,
            @InfoParam(ParamTag.POSITION) double low, @InfoParam(ParamTag.POSITION) double high) {
        low += EPSILON;
        high -= EPSILON;
        if (Math.abs(delta) < EPSILON) return origin > low && origin < high;
        return interval(origin, delta, low, high);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    private boolean interval(@InfoParam(ParamTag.ORIGIN) double origin, @InfoParam(ParamTag.DELTA) double delta,
            @InfoParam(ParamTag.POSITION) double low, @InfoParam(ParamTag.POSITION) double high) {
        if (delta == 0) return origin >= low && origin < high;
        double a = (low - origin) / delta;
        double b = (high - origin) / delta;
        enter = Math.max(enter, Math.min(a, b));
        leave = Math.min(leave, Math.max(a, b));
        return enter < leave;
    }

    /** Endpoints obey floor ownership. Two faces can meet along the way without any gap. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    void support(@InfoParam(ParamTag.AREA) Box3d face) {
        origin |= GroundSupport.contains(face, from.x(), from.z());
        destination |= GroundSupport.contains(face, to.x(), to.z());
        enter = 0;
        leave = 1;
        if (!interval(from.x(), to.x() - from.x(), face.minX(), face.maxX())
                || !interval(from.z(), to.z() - from.z(), face.minZ(), face.maxZ())) return;
        if (count == intervals.length) intervals = Arrays.copyOf(intervals, count * 2);
        intervals[count++] = enter;
        intervals[count++] = leave;
    }

    /** First boundary of missing ground, or null for uninterrupted centre support. */
    @InfoMethod({MethodTag.NAVIGATION, MethodTag.TERRAIN, MethodTag.ASSESSMENT})
    Vec3d firstGap() {
        if (!origin) return from;
        double end = 0;
        while (end < 1) {
            double next = end;
            for (int i = 0; i < count; i += 2) {
                if (intervals[i] <= end) next = Math.max(next, intervals[i + 1]);
            }
            if (next == end) return from.add(to.subtract(from).scale(end));
            end = next;
        }
        return destination ? null : to;
    }
}
