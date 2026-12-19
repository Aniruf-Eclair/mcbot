package mcbot.platform.api.entity.simulate.entitySet.domain;

import java.util.List;
import lombok.Data;
import lombok.NonNull;
import mcbot.common.basic.BasicParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** Candidate entities for future simulate roll-forward grouping (R0: one singleton set per ref). */
@Data
public class SimulateEntitySetParam implements BasicParam {
    @InfoParam({ParamTag.EVIDENCE, ParamTag.REFERENCE})
    @NonNull List<EntityRef> candidates;
}