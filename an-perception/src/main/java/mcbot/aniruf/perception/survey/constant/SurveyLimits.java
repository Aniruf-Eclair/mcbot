package mcbot.aniruf.perception.survey.constant;

import mcbot.platform.api.entity.entitySet.motion.constant.EntitySetMotionDefaults;
import java.util.List;
import mcbot.aniruf.perception.common.ObservationLimits;
import mcbot.aniruf.perception.survey.enums.PerceptionSection;

public final class SurveyLimits {
    public static final List<PerceptionSection> DEFAULT_SECTIONS =
            List.of(PerceptionSection.body, PerceptionSection.nearby, PerceptionSection.visible);
    public static final double DEFAULT_RADIUS = 12;
    public static final double MAX_RADIUS = 32;
    public static final int PASSIVE_INTERVAL = 4;
    public static final int PASSIVE_CANDIDATES = 64;
    public static final int PASSIVE_RAYS = 12;
    public static final int PASSIVE_RANGE = 16;
    public static final int MEMORY_TICKS = 40;
    public static final int ENTITY_LIMIT = 8;
    public static final int EFFECT_LIMIT = 8;
    public static final int GROUP_LIMIT = 16;
    public static final int GROUP_SAMPLES = EntitySetMotionDefaults.MIN_HISTORY_SAMPLES;
    public static final int FRONT_HORIZONTAL_DEGREES = ObservationLimits.FRONT_HORIZONTAL;
    public static final int FRONT_VERTICAL_DEGREES = ObservationLimits.FRONT_VERTICAL;
    public static final int LANDMARK_INSPECTIONS = 36;
    // Within the existing inspection and display limits. Unused places stay available to other hits.
    public static final int BLOCK_ENTITY_INSPECTIONS = 3;
    public static final int BLOCK_ENTITY_MATERIALS = 2;
    public static final int SUMMARY_LIMIT = 6;
    public static final int LANDMARK_LIMIT = 8;
    public static final int COMBINED_ENTRY_LIMIT = 16;
    // Per frame, shared by every visible survey on this binding. Native reads yield between casts.
    public static final long SCAN_NANOS = 2_000_000;
    public static final int ENTITY_RAYS = 128;
    public static final int FRONT_RAYS = 256;
    public static final int MAX_RESTARTS = 1;
    public static final int GRID_TICKS = 10;
    public static final int INSPECTION_TICKS = 13;
    public static final int SURVEY_TICKS = 16;
    public static final double EYE_TOLERANCE = 0.5;
    public static final double ANGLE_TOLERANCE = 8;

    private SurveyLimits() {}
}
