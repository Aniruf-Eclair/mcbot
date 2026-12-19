package mcbot.attention.gaze.domain;

import static mcbot.common.information.enums.InfoUnit.TICK;
import static mcbot.common.information.enums.ParamTag.*;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;

/** Detached observations published in this binding at the indicated server tick. */
@Data
@EqualsAndHashCode(callSuper = true)
@AllArgsConstructor
public final class IdleGazeSnapshotParam extends AnirufParam {
    @InfoParam(REFERENCE)
    private Long generation;
    @InfoParam(DIMENSION)
    private String dimension;
    @InfoParam(value = SAMPLE_TICK, unit = TICK)
    private Long serverTick;
    @InfoParam({COLLECTION, EVIDENCE})
    private List<IdleGazeSourceView> sources;
}
