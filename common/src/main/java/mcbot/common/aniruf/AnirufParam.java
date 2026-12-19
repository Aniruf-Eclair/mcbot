package mcbot.common.aniruf;

import lombok.Data;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** MC-facing bound input base in {@code <A>/<B>/domain/*Param}. */
@Data
public abstract class AnirufParam implements BasicParam {
    /** Epoch millis when bound; null if unset. */
    @InfoParam(ParamTag.TIMESTAMP)
    private Long timestamp;
}