package mcbot.attention.information.domain;

import static mcbot.common.information.enums.ParamTag.*;

import java.lang.reflect.Field;
import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Only trusted detached camera facts and published references, never an MCP result or its callbacks. */
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(onlyExplicitlyIncluded = true)
public final class VisualSample extends AnirufResult {
    @InfoParam({SUBJECT, REFERENCE})
    private final Object binding;
    @InfoParam(SAMPLE_TICK)
    private final Long tick;
    @InfoParam({POSITION, EYE})
    private final VecCoords eye;
    @InfoParam({ORIENTATION, YAW})
    private final Float yaw;
    @InfoParam({ORIENTATION, PITCH})
    private final Float pitch;
    @InfoParam(TRUNCATED)
    private final boolean truncated;
    @InfoParam(COLLECTION)
    private final Field entities;
    @InfoParam(REFERENCE)
    private final Map<SubjectKey, String> references;
    @InfoParam(METADATA)
    private final Map<ParamTag, Field> fields;
    @InfoParam(EVIDENCE)
    private final Map<SubjectKey, Appearance> ordinary;
}
