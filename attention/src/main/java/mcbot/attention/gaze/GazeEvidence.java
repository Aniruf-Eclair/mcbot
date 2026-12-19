package mcbot.attention.gaze;

import static mcbot.attention.gaze.constant.IdleGazeLimits.*;
import static mcbot.attention.gaze.enums.IdleGazeRange.*;
import static mcbot.attention.gaze.enums.IdleGazeSector.*;
import static mcbot.attention.gaze.enums.IdleGazeSource.*;
import static mcbot.attention.gaze.enums.IdleGazeStrength.*;

import lombok.Value;
import mcbot.attention.algorithm.spatial.SpatialChange;
import mcbot.attention.gaze.domain.IdleGazeEvidenceView;
import mcbot.attention.gaze.enums.IdleGazeRange;
import mcbot.attention.gaze.enums.IdleGazeSector;
import mcbot.attention.gaze.enums.IdleGazeSource;
import mcbot.attention.gaze.enums.IdleGazeStrength;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

@Value
public class GazeEvidence {
    private static final IdleGazeSector[] SECTORS = IdleGazeSector.values();

    IdleGazeSource source;
    long id;
    long sampleTick;
    long publishedTick;
    long expiresTick;
    Vec3d eyes;
    float yaw;
    float pitch;
    String key;
    IdleGazeSector sector;
    IdleGazeRange range;
    IdleGazeStrength strength;
    Boolean approaching;
    String type;
    boolean hostile;
    Vec3d point;
    Vec3d velocity;
    boolean step;
    String soundKind;
    String soundClassKey;
    boolean identifiedSound;
    int repeats;

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.VISION, MethodTag.SOUND})
    static GazeEvidence read(@InfoParam(ParamTag.SOURCE) IdleGazeSource source,
            @InfoParam(ParamTag.EVIDENCE) IdleGazeEvidenceView row, @InfoParam(ParamTag.TIMESTAMP) long tick) {
        int ttl = source == SOUND ? SOUND_TICKS : VISUAL_TICKS;
        if (row == null || row.getObservationId() == null || row.getObservationId() < 0 || row.getSampleTick() == null
                || row.getSampleTick() < 0 || row.getSampleTick() > tick || tick - row.getSampleTick() >= ttl
                || !finite(row.getEyePosition()) || !finite(row.getYaw()) || !finite(row.getPitch())) return null;
        Vec3d point = source == CENTER && finite(row.getHitPos()) ? row.getHitPos() : null;
        var sector = point == null ? row.getSector() : bearing(row.getEyePosition(), point);
        if (source == CENTER && point == null || sector == null || sector == HERE) return null;

        var range = row.getRange();
        if (range == null && point != null) {
            double distance = row.getEyePosition().distanceToSqr(point);
            range = distance <= 4 ? CLOSE : distance <= 16 ? NEAR : distance <= 64 ? OUTER : FAR;
        }
        String soundClass = source == SOUND ? token(row.getSoundClass()) : null;
        String kind = source == SOUND ? token(row.getSoundKind()) : null;
        boolean step = stepFlag(kind, soundClass);
        Vec3d velocity = source != SOUND && finite(row.getVelocity()) ? row.getVelocity() : null;
        return new GazeEvidence(source, row.getObservationId(), row.getSampleTick(), tick, row.getSampleTick() + ttl,
                row.getEyePosition(), row.getYaw(), row.getPitch(), token(row.getAssociationKey()), sector, range,
                row.getStrength(), source == SOUND ? null : row.getApproaching(), token(row.getType()),
                source == CENTER && Boolean.TRUE.equals(row.getHostile()), point, velocity, step, kind, soundClass,
                soundClass != null, row.getRepeats() == null ? 1 : Math.max(1, row.getRepeats()));
    }

    public boolean isTransientKind() {
        return "TRANSIENT".equals(soundKind);
    }

    public boolean isLoopKind() {
        return "LOOP".equals(soundKind);
    }

    public boolean isStep() {
        return step;
    }

    private static boolean stepFlag(String kind, String sound) {
        if ("STEP".equals(kind)) return true;
        return sound != null && (sound.equals("step") || sound.equals("footstep") || sound.endsWith(".step"));
    }

    public boolean live(long tick) {
        return tick >= publishedTick && tick < expiresTick;
    }

    public boolean isApproach() {
        return Boolean.TRUE.equals(approaching);
    }

    public boolean urgent() {
        return isApproach() && (range == CLOSE || range == NEAR && strength == STRONG)
                || source == SOUND && identifiedSound && !step && strength == STRONG;
    }

    public boolean isPlayer() {
        return "minecraft:player".equals(type) || "player".equals(type);
    }

    public boolean hasVelocity() {
        return velocity != null && velocity.lengthSquared() >= MIN_WORLD_SPEED_SQUARED;
    }

    boolean samePose(@InfoParam(ParamTag.EVIDENCE) GazeEvidence previous) {
        return eyes.distanceToSqr(previous.eyes) <= 0.0025
                && Math.abs(SpatialChange.yawDelta(yaw, previous.yaw)) <= 0.05
                && Math.abs(pitch - previous.pitch) <= 0.05;
    }

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.ASSESSMENT})
    static boolean matchingPose(@InfoParam({ParamTag.PREVIOUS, ParamTag.YAW}) float fromYaw,
            @InfoParam({ParamTag.PREVIOUS, ParamTag.PITCH}) float fromPitch,
            @InfoParam({ParamTag.CURRENT, ParamTag.YAW}) float toYaw,
            @InfoParam({ParamTag.CURRENT, ParamTag.PITCH}) float toPitch) {
        return Math.abs(SpatialChange.yawDelta(toYaw, fromYaw)) <= AIM_TOLERANCE_DEGREES
                && Math.abs(toPitch - fromPitch) <= AIM_TOLERANCE_DEGREES;
    }

    static boolean finite(Float value) {
        return value != null && Float.isFinite(value);
    }

    static boolean finite(Vec3d value) {
        return value != null && SpatialChange.finite(value);
    }

    static boolean adjacent(IdleGazeSector a, IdleGazeSector b) {
        if (a == b) return true;
        if (a == null || b == null || a.ordinal() >= 8 || b.ordinal() >= 8) return false;
        int gap = Math.abs(a.ordinal() - b.ordinal());
        return gap == 1 || gap == 7;
    }

    @InfoMethod({MethodTag.VISION, MethodTag.OBSERVATION})
    private static IdleGazeSector bearing(@InfoParam(ParamTag.EYE) Vec3d eyes, @InfoParam(ParamTag.POSITION) Vec3d p) {
        double dx = p.x() - eyes.x(), dz = p.z() - eyes.z();
        if (Math.hypot(dx, dz) < 0.001) {
            if (Math.abs(p.y() - eyes.y()) < 0.001) return HERE;
            return p.y() > eyes.y() ? UP : DOWN;
        }
        return bearing(Math.toDegrees(Math.atan2(-dx, dz)));
    }

    static IdleGazeSector bearing(double yaw) {
        return SECTORS[Math.floorMod((int) Math.round((yaw % 360) / 45), 8)];
    }

    private static String token(String value) {
        return value == null || value.length() > 128 || value.isBlank() ? null : value;
    }
}