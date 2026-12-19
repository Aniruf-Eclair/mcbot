package mcbot.aniruf.behavior.move.domain;

import java.util.concurrent.CompletionStage;
import java.util.function.LongSupplier;
import lombok.Data;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** A rejected submission has no id and an already completed outcome. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class MoveTicket extends AnirufResult {
    @InfoParam(ParamTag.IDENTITY)
    private final Long id;
    @InfoParam(ParamTag.RESULT)
    private final CompletionStage<MoveResult> completion;
    /** Read-only, monotonic progress marker. Safe to poll off the server thread. */
    @InfoParam(ParamTag.PROGRESS)
    private final transient LongSupplier progress;
}
