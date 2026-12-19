package mcbot.aniruf.posture.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@EqualsAndHashCode(callSuper = true)
public final class PostureParam extends AnirufParam {
    @InfoParam(ParamTag.CONSTRAINT)
    private final boolean includeMotion;
}
