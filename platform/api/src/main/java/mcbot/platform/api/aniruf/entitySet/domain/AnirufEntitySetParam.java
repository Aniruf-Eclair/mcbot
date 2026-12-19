package mcbot.platform.api.aniruf.entitySet.domain;

import java.util.List;
import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;

/** Input for grouping aniruf bodies by spatial connectivity after live reads. */
@Data
public class AnirufEntitySetParam implements BasicParam {
    @InfoParam(ParamTag.REFERENCE)
    @NonNull List<AnirufRef> anirufs;
    @InfoParam(ParamTag.CONSTRAINT)
    double maxGap;
}