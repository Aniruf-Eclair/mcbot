package mcbot.attention.gaze.domain;

import static mcbot.common.information.enums.ParamTag.*;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import mcbot.attention.gaze.enums.IdleGazeCoverage;
import mcbot.attention.gaze.enums.IdleGazeSource;
import mcbot.common.information.annotation.InfoParam;

/** One independent source publication. Increasing versions distinguish publications from repeated reads. */
@Data
@AllArgsConstructor
public final class IdleGazeSourceView {
    @InfoParam(SOURCE)
    private IdleGazeSource source;
    @InfoParam(METADATA)
    private Long version;
    @InfoParam(LIMITATION)
    private IdleGazeCoverage coverage;
    @InfoParam(TRUNCATED)
    private boolean truncated;
    @InfoParam({COLLECTION, EVIDENCE})
    private List<IdleGazeEvidenceView> evidence;
}
