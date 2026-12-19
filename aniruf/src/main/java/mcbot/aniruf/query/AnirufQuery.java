package mcbot.aniruf.query;

import mcbot.common.aniruf.AnirufParam;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** A reusable read-only operation. Freeze the input here, without querying the world on the caller's thread. */
@FunctionalInterface
public interface AnirufQuery<P extends AnirufParam, R extends AnirufResult> {
    @InfoMethod(MethodTag.OBSERVATION)
    QuerySampler<R> prepare(@InfoParam(ParamTag.CONSTRAINT) P param);
}
