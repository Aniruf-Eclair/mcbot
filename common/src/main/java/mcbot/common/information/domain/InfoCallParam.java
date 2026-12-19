package mcbot.common.information.domain;

import lombok.Data;
import lombok.ToString;
import mcbot.common.basic.BasicParam;

/** Borrowed inputs and already completed output of a single invocation. */
@Data
@ToString(onlyExplicitlyIncluded = true)
public final class InfoCallParam implements BasicParam {
    private final Object[] arguments;
    private final Object result;
}
