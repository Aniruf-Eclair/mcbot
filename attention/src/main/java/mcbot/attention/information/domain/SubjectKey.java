package mcbot.attention.information.domain;

import static mcbot.common.information.enums.ParamTag.*;

import java.util.UUID;
import lombok.Data;
import lombok.ToString;
import mcbot.common.basic.BasicParam;
import mcbot.common.domain.Coords;
import mcbot.common.information.annotation.InfoParam;

/** An entity UUID or an integer cell, independent of the sampled attribute and issued reference. */
@Data
@ToString(onlyExplicitlyIncluded = true)
public final class SubjectKey implements BasicParam {
    @InfoParam(DIMENSION)
    private final String dimension;
    @InfoParam(IDENTITY)
    private final UUID identity;
    @InfoParam({POSITION, BLOCK_CELL})
    private final Coords cell;
}
