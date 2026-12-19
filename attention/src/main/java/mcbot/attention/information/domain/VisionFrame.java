package mcbot.attention.information.domain;

import static mcbot.common.information.enums.ParamTag.*;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;

/** Invocation-local. Null list entries are unconfirmed rows pinned to the original index. */
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(onlyExplicitlyIncluded = true)
public final class VisionFrame extends AnirufResult {
    @InfoParam({SUBJECT, REFERENCE})
    private final Object binding;
    @InfoParam(SAMPLE_TICK)
    private final Long tick;
    @InfoParam({VISIBILITY, EVIDENCE})
    private final Map<Field, List<SubjectKey>> lists = new LinkedHashMap<>();
    // All positive hits. Only cells have a type to compare.
    @InfoParam({TYPE, CURRENT})
    private final Map<SubjectKey, String> hits = new LinkedHashMap<>();
    @InfoParam({THREAT, CURRENT})
    private final Set<SubjectKey> threats = new HashSet<>();
    @InfoParam(RISK)
    private final Map<SubjectKey, Integer> risk = new HashMap<>();
    @InfoParam(PRIORITY)
    private final Map<SubjectKey, Integer> vigilance = new HashMap<>();
    // An absent threat value cannot certify that a row is safe to shorten.
    @InfoParam({THREAT, EVIDENCE})
    private final Set<SubjectKey> confirmedOrdinary = new HashSet<>();
    @InfoParam(REFERENCE)
    private final Map<String, SubjectKey> references = new HashMap<>();
}
