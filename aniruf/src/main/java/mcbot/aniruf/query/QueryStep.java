package mcbot.aniruf.query;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import mcbot.aniruf.exception.AnirufException;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** One slice either yields, finishes inline, or hands a detached snapshot to a pure calculation. */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class QueryStep<R extends AnirufResult> {
    @InfoParam(ParamTag.RESULT)
    final R result;
    final Supplier<R> calculation;

    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    public static <R extends AnirufResult> QueryStep<R> defer() {
        return new QueryStep<>(null, null);
    }

    @InfoMethod(MethodTag.OBSERVATION)
    public static <R extends AnirufResult> QueryStep<R> ready(@InfoParam(ParamTag.RESULT) R result) {
        return new QueryStep<>(AnirufException.required(result, "result"), null);
    }

    /** Prefer a static method reference. Neither argument may hold a frame, session, reader, or mutable live state. */
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    public static <S, R extends AnirufResult> QueryStep<R> compute(
            @InfoParam(ParamTag.EVIDENCE) S snapshot, Function<S, R> calculate) {
        AnirufException.required(snapshot, "snapshot");
        AnirufException.required(calculate, "calculate");
        return new QueryStep<>(null, () -> AnirufException.required(calculate.apply(snapshot), "result"));
    }

    /**
     * As for compute, use only detached inputs. An empty result resumes the same sampler on
     * the server thread, with its original binding, deadline and cancellation handle intact.
     */
    @InfoMethod({MethodTag.OBSERVATION, MethodTag.STATE})
    public static <S, R extends AnirufResult> QueryStep<R> probe(
            @InfoParam(ParamTag.EVIDENCE) S snapshot, Function<S, Optional<R>> calculate) {
        AnirufException.required(snapshot, "snapshot");
        AnirufException.required(calculate, "calculate");
        return new QueryStep<>(null, () -> AnirufException.required(calculate.apply(snapshot), "probe").orElse(null));
    }
}
