package mcbot.common.domain;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/**
 * Block-grid integer coordinates only ({@code int} x/y/z).
 *
 * <p>Use for block cells and chunk-aligned indices—not for entity world positions (see {@link VecCoords}).
 */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class Coords {
    @InfoParam(ParamTag.POSITION)
    int x;
    @InfoParam(ParamTag.POSITION)
    int y;
    @InfoParam(ParamTag.POSITION)
    int z;
}