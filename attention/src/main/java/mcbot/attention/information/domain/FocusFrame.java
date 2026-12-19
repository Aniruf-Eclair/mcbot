package mcbot.attention.information.domain;

import static mcbot.common.information.enums.ParamTag.*;

import java.lang.reflect.Field;
import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.spatial.Vec3d;

/** Invocation-local. Both maps follow the producer's original list order. */
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(onlyExplicitlyIncluded = true)
public final class FocusFrame extends AnirufResult {
    private final Field list;
    @InfoParam({SUBJECT, REFERENCE})
    private final Object binding;
    @InfoParam(SAMPLE_TICK)
    private final Long tick;
    @InfoParam(ORIGIN)
    private final Vec3d origin;
    @InfoParam({COLLECTION, EVIDENCE})
    private final Map<InformationKey, Vec3d> points;
    @InfoParam(REFERENCE)
    private final Map<String, SubjectKey> references;
}
