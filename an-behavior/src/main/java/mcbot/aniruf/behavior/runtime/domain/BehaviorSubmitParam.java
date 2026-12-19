package mcbot.aniruf.behavior.runtime.domain;

import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import mcbot.aniruf.behavior.runtime.enums.BehaviorResidency;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.task.scheduler.TaskQueue;
import org.springframework.lang.Nullable;

@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public final class BehaviorSubmitParam extends AnirufParam {
    @InfoParam(ParamTag.COLLECTION)
    private Set<String> resources;
    @InfoParam(ParamTag.PRIORITY)
    private TaskQueue.Priority priority;
    @InfoParam(ParamTag.CONSTRAINT)
    private BehaviorResidency residency;
    @InfoParam(ParamTag.DURATION)
    @Nullable
    private Long timeoutTicks;
}