package mcbot.aniruf.behavior.runtime.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import mcbot.aniruf.behavior.runtime.BehaviorJobHandle;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import org.springframework.lang.Nullable;

@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public final class BehaviorSubmitResult extends AnirufResult {
    @InfoParam(ParamTag.STATUS)
    private Boolean accepted;
    @InfoParam(ParamTag.IDENTITY)
    @Nullable
    private Long taskId;
    @InfoParam(ParamTag.REFERENCE)
    @Nullable
    private AnirufRef binding;
    @InfoParam(ParamTag.TIMESTAMP)
    @Nullable
    private Long submittedTick;
    @InfoParam(ParamTag.RESULT)
    @Nullable
    private BehaviorJobHandle handle;
}