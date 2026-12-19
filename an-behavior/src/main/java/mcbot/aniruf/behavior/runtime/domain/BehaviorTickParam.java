package mcbot.aniruf.behavior.runtime.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;

@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public final class BehaviorTickParam extends AnirufParam {
    @InfoParam(ParamTag.IDENTITY)
    private Long taskId;
    @InfoParam(ParamTag.OWNER)
    private Long owner;
    @InfoParam(ParamTag.EVIDENCE)
    private Long run;
    @InfoParam(ParamTag.REFERENCE)
    private AnirufRef binding;
    @InfoParam(ParamTag.TIMESTAMP)
    private Long runtimeTick;
    @InfoParam(ParamTag.TIMESTAMP)
    private Long worldTime;
}