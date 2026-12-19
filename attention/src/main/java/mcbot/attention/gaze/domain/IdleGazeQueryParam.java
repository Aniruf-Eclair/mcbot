package mcbot.attention.gaze.domain;

import static mcbot.common.information.enums.InfoUnit.TICK;
import static mcbot.common.information.enums.ParamTag.*;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;

/** Current authoritative binding and server clock for a suggestion read. */
@Data
@EqualsAndHashCode(callSuper = true)
@AllArgsConstructor
public final class IdleGazeQueryParam extends AnirufParam {
    @InfoParam(REFERENCE)
    private Long generation;
    @InfoParam(DIMENSION)
    private String dimension;
    @InfoParam(value = SAMPLE_TICK, unit = TICK)
    private Long serverTick;
}
