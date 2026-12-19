package mcbot.aniruf.query;

import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Per-request cursor. Only sample() may advance the request. Never retain a frame across slices. */
@FunctionalInterface
public interface QuerySampler<R extends AnirufResult> {
    @InfoMethod(MethodTag.OBSERVATION)
    QueryStep<R> sample(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame);

    /** Optional read-ahead for a deferred request. Do not complete requests or dispatch work here. */
    @InfoMethod(MethodTag.OBSERVATION)
    default void prefetch(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) {}

    /** Recheck a detached calculation on the server thread. False resumes the same request. */
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.ASSESSMENT})
    default boolean current(@InfoParam(ParamTag.EVIDENCE) QueryFrame frame) { return true; }
}
