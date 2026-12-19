package mcbot.aniruf.perception.look;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import mcbot.aniruf.perception.look.domain.LookAtParam;
import mcbot.aniruf.perception.look.domain.LookAtResult;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Submit on the server thread. The callback returns the original cancellable survey future.
 * The look is held from verified alignment until that survey terminates or loses the view. */
@FunctionalInterface
public interface LookControl<R extends AnirufResult> {
    @InfoMethod({MethodTag.POSTURE, MethodTag.VISION, MethodTag.INTENTION})
    CompletableFuture<R> observe(@InfoParam(ParamTag.GOAL) LookAtParam target,
            Function<LookAtResult, CompletableFuture<R>> sample);
}
