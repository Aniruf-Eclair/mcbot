package mcbot.attention.algorithm.spatial;

import static mcbot.attention.algorithm.spatial.domain.ForecastAvailability.*;
import static mcbot.common.information.enums.ParamTag.*;

import java.util.ArrayList;
import java.util.List;
import mcbot.attention.algorithm.spatial.domain.Approach;
import mcbot.attention.algorithm.spatial.domain.ForecastAvailability;
import mcbot.attention.algorithm.spatial.domain.MotionTrend;
import mcbot.attention.algorithm.spatial.domain.SubjectKinematics;
import mcbot.attention.information.domain.SubjectKey;
import mcbot.attention.observation.SightWindow;
import mcbot.attention.observation.domain.ObservedFrame;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** Short linear trends only. Never simulate entities or extrapolate through a missing observation. */
public final class MotionForecast {
    public static final int HORIZON = 4;
    // Measured positions are rounded to tenths. Reject jitter, discontinuities and abrupt changes.
    private static final double STILL = .035;
    private static final double MOVING = .065;
    private static final double MAX_SPEED = .8;

    private MotionForecast() {}

    @InfoMethod({MethodTag.VISION, MethodTag.PREDICTION})
    public static MotionTrend estimate(@InfoParam(EVIDENCE) List<ObservedFrame> frames,
            @InfoParam(SUBJECT) SubjectKey key, @InfoParam(TYPE) String type,
            @InfoParam(SAMPLE_TICK) long frameTick, @InfoParam(POSITION) Vec3d rendered,
            @InfoParam(VELOCITY) Vec3d clientVelocity, @InfoParam(THREAT) Boolean threat) {
        if (frames.size() < 2 || type == null || rendered == null || clientVelocity == null
                || !SpatialChange.finite(rendered) || !SpatialChange.finite(clientVelocity)) return null;
        var suffix = uninterruptedSuffix(frames, key, type);
        if (suffix.fail() != null || suffix.count() < 2) return null;
        int last = frames.size() - 1;
        var end = frames.get(last);
        var current = end.getContacts().get(key);
        long skew = frameTick - end.getWorldTick();
        if (current == null || !type.equals(current.getType()) || threat == null || !threat.equals(current.getThreat())
                || Math.abs(skew) > SightWindow.INTERVAL) return null;
        var motion = measuredMotion(frames, key, suffix.start(), last);
        if (motion == null) return null;
        var velocity = motion.step().getVelocity();
        double speed = velocity.length();
        if (speed > MAX_SPEED || motion.prior().getVelocity().length() > MAX_SPEED
                || current.getPosition().add(velocity.scale(skew)).distanceTo(rendered) > .45 + speed * 2) return null;
        boolean stopped = speed < STILL && clientVelocity.length() < STILL;
        boolean moving = speed >= MOVING && similar(velocity, clientVelocity);
        if (!moving && !stopped) return null;
        String change = null;
        var previous = frames.get(last - 1).getContacts().get(key);
        if (threat && Boolean.FALSE.equals(previous.getThreat())) change = "新威胁";
        Vec3d displacement = null;
        if (suffix.count() >= 3) {
            var before = motion.prior().getVelocity();
            if (moving && similar(before, velocity)) {
                displacement = velocity.add(before).scale(HORIZON * .5);
                if (change == null && motion.step().getStreak() == 2) change = "连续靠近";
            } else if (change == null) {
                if (stopped && before.length() >= MOVING) change = "停下";
                else if (moving && before.length() < STILL) change = "开始移动";
                else if (moving && before.length() >= MOVING
                        && before.normalize().dot(velocity.normalize()) < .7) change = "转向";
            }
        }
        return change == null && displacement == null ? null : new MotionTrend(end.getWorldTick(), change, displacement);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.PREDICTION})
    public static SubjectKinematics measuredKinematics(@InfoParam(EVIDENCE) List<ObservedFrame> frames,
            @InfoParam(SUBJECT) SubjectKey key, @InfoParam(TYPE) String type) {
        if (frames == null || frames.isEmpty() || type == null) return null;
        int last = frames.size() - 1;
        var end = frames.get(last);
        var current = end.getContacts().get(key);
        if (current == null || !type.equals(current.getType())
                || !SpatialChange.finite(current.getPosition())) return null;
        var suffix = uninterruptedSuffix(frames, key, type);
        Vec3d velocity = null;
        if (suffix.fail() == null && suffix.count() >= 2) {
            var motion = measuredMotion(frames, key, suffix.start(), last);
            if (motion != null) velocity = motion.step().getVelocity();
        }
        return SubjectKinematics.of(current.getPosition(), velocity);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.PREDICTION})
    public static ForecastAvailability availability(@InfoParam(EVIDENCE) List<ObservedFrame> frames,
            @InfoParam(SUBJECT) SubjectKey key, @InfoParam(TYPE) String type,
            @InfoParam(SAMPLE_TICK) Long frameTick, @InfoParam(POSITION) Vec3d rendered,
            @InfoParam(VELOCITY) Vec3d clientVelocity, @InfoParam(THREAT) Boolean threat) {
        if (frames == null || frames.isEmpty()) return unavailable("no_history");
        if (frames.size() < 2 || type == null || threat == null) return unavailable("insufficient_continuous_samples");
        if (rendered != null && (clientVelocity == null || !SpatialChange.finite(rendered)
                || !SpatialChange.finite(clientVelocity))) return unavailable("non_finite_pose");
        if (rendered == null && clientVelocity != null && !SpatialChange.finite(clientVelocity)) {
            return unavailable("non_finite_pose");
        }
        int last = frames.size() - 1;
        var end = frames.get(last);
        var current = end.getContacts().get(key);
        if (current == null) return unavailable("missing_subject");
        if (!type.equals(current.getType())) return unavailable("type_mismatch");
        if (!threat.equals(current.getThreat())) return unavailable("threat_flag_mismatch");
        if (frameTick == null) return unavailable("missing_request_clock");
        long skew = frameTick - end.getWorldTick();
        // Expiry is the last sample plus the fixed horizon, judged at the caller's request tick.
        if (skew >= HORIZON) return unavailable("expired");
        if (Math.abs(skew) > SightWindow.INTERVAL) return unavailable("frame_clock_skew");
        var suffix = uninterruptedSuffix(frames, key, type);
        if (suffix.fail() != null) return unavailable(suffix.fail());
        if (suffix.count() < 2) return unavailable("insufficient_continuous_samples");
        var sourceTicks = suffix.clientTicks();
        long worldFrom = frames.get(suffix.start()).getWorldTick();
        long worldTo = end.getWorldTick();
        long expiry = worldTo + HORIZON;
        String verification = rendered == null ? UNVERIFIED : VERIFIED;
        var motion = measuredMotion(frames, key, suffix.start(), last);
        if (motion == null) return unavailable("insufficient_continuous_samples");
        var velocity = motion.step().getVelocity();
        double speed = velocity.length();
        if (speed > MAX_SPEED || motion.prior().getVelocity().length() > MAX_SPEED) return unavailable("excessive_speed");
        if (rendered != null) {
            if (current.getPosition().add(velocity.scale(skew)).distanceTo(rendered) > .45 + speed * 2) {
                return unavailable("render_pose_mismatch");
            }
        }
        Vec3d client = clientVelocity == null ? velocity : clientVelocity;
        boolean stopped = speed < STILL && client.length() < STILL;
        boolean moving = speed >= MOVING && (rendered == null || similar(velocity, client));
        if (!moving && !stopped) {
            if (speed >= MOVING && rendered != null && clientVelocity != null && !similar(velocity, clientVelocity)) {
                return unavailable("velocity_client_mismatch");
            }
            return unavailable("inconsistent_motion");
        }
        if (stopped) {
            if (suffix.count() >= 3 && motion.prior().getVelocity().length() >= MOVING) {
                var trend = new MotionTrend(end.getWorldTick(), "停下", null);
                return degraded("stopped_no_extrapolation", sourceTicks, worldFrom, worldTo, expiry,
                        BASIS_CONTINUOUS_HISTORY, verification, null, trend);
            }
            return unavailable("frozen");
        }
        String change = null;
        var previous = frames.get(last - 1).getContacts().get(key);
        if (threat && Boolean.FALSE.equals(previous.getThreat())) change = "新威胁";
        Vec3d displacement = null;
        String confidence = rendered == null ? BASIS_PARTIAL_VISIBILITY : BASIS_HIGH_AGREEMENT;
        if (suffix.count() >= 3) {
            var before = motion.prior().getVelocity();
            if (similar(before, velocity)) {
                displacement = velocity.add(before).scale(HORIZON * .5);
                confidence = BASIS_CONTINUOUS_HISTORY;
                if (rendered != null && clientVelocity != null && similar(velocity, clientVelocity)) {
                    confidence = BASIS_HIGH_AGREEMENT;
                }
                if (change == null && motion.step().getStreak() == 2) change = "连续靠近";
            } else if (change == null) {
                if (before.length() >= MOVING && before.normalize().dot(velocity.normalize()) < .7) {
                    return unavailable("sudden_turn");
                }
                if (before.length() < STILL) change = "开始移动";
                else return unavailable("abnormal_acceleration");
            }
        } else {
            return unavailable("insufficient_velocity_history");
        }
        if (displacement == null) {
            if (change == null) return unavailable("no_extrapolation");
            var trend = new MotionTrend(end.getWorldTick(), change, null);
            return degraded("change_only_no_position", sourceTicks, worldFrom, worldTo, expiry, confidence, verification,
                    null, trend);
        }
        var trend = new MotionTrend(end.getWorldTick(), change, displacement);
        return available(sourceTicks, worldFrom, worldTo, expiry, confidence, verification, displacement, trend);
    }

    private static Suffix uninterruptedSuffix(List<ObservedFrame> frames, SubjectKey key, String type) {
        int last = frames.size() - 1;
        var end = frames.get(last);
        int start = last;
        String fail = null;
        var ticks = new ArrayList<Long>();
        for (int i = last; i >= 0; i--) {
            var frame = frames.get(i);
            var contact = frame.getContacts().get(key);
            if (contact == null || !type.equals(contact.getType()) || frame.getBinding() != end.getBinding()
                    || !SpatialChange.finite(contact.getPosition()) || !SpatialChange.finite(frame.getEye())) {
                if (frame.getBinding() != end.getBinding()) fail = "binding_generation_changed";
                else if (contact == null) fail = "partial_visibility_gap";
                else fail = "insufficient_continuous_samples";
                break;
            }
            if (i < last) {
                var next = frames.get(i + 1);
                long gap = next.getWorldTick() - frame.getWorldTick();
                if (gap < SightWindow.INTERVAL) {
                    fail = "short_sample_gap";
                    break;
                }
                if (gap > SightWindow.INTERVAL + 2) {
                    fail = "long_sample_gap";
                    break;
                }
                if (gap != next.getTick() - frame.getTick()) {
                    fail = "sample_clock_mismatch";
                    break;
                }
                if (next.getEye().distanceTo(frame.getEye()) > gap) {
                    fail = "observer_pose_jump";
                    break;
                }
            }
            start = i;
        }
        if (fail == null) {
            ticks.clear();
            for (int i = start; i <= last; i++) ticks.add(frames.get(i).getTick());
        }
        int count = fail == null ? last - start + 1 : 0;
        return new Suffix(start, count, fail, List.copyOf(ticks));
    }

    private static Motion measuredMotion(List<ObservedFrame> frames, SubjectKey key, int start, int last) {
        Approach prior = null;
        Approach step = null;
        for (int i = start; i <= last; i++) {
            var frame = frames.get(i);
            var old = step == null ? frame : frames.get(i - 1);
            prior = step;
            step = RelativeMotion.measure(prior, frame.getContacts().get(key).getPosition(),
                    old.getEye(), frame.getEye(), frame.getWorldTick() - old.getWorldTick());
        }
        return step == null ? null : new Motion(prior, step);
    }

    private static ForecastAvailability available(List<Long> sourceTicks, long worldFrom, long worldTo, long expiry,
            String confidence, String verification, Vec3d displacement, MotionTrend trend) {
        return new ForecastAvailability(STATUS_AVAILABLE, null, HORIZON, sourceTicks, worldFrom, worldTo,
                expiry, confidence, verification, displacement, trend);
    }

    private static ForecastAvailability degraded(String reason, List<Long> sourceTicks, long worldFrom, long worldTo,
            long expiry, String confidence, String verification, Vec3d displacement, MotionTrend trend) {
        return new ForecastAvailability(STATUS_DEGRADED, reason, HORIZON, sourceTicks, worldFrom, worldTo,
                expiry, confidence, verification, displacement, trend);
    }

    @InfoMethod({MethodTag.VISION, MethodTag.ASSESSMENT})
    private static boolean similar(@InfoParam(VELOCITY) Vec3d a, @InfoParam(VELOCITY) Vec3d b) {
        return a.length() >= MOVING && b.length() >= MOVING && b.length() <= MAX_SPEED
                && a.distanceTo(b) <= .4 * a.length();
    }

    private record Suffix(int start, int count, String fail, List<Long> clientTicks) {}

    private record Motion(Approach prior, Approach step) {}
}