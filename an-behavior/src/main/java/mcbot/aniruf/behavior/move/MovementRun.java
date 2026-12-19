package mcbot.aniruf.behavior.move;

import mcbot.aniruf.behavior.move.enums.MoveOutcome;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntitySnapshot;

/** Movement execution. Closing a dispatch releases its offers and in-flight work. */
public interface MovementRun extends AutoCloseable {
    @InfoMethod({MethodTag.MOVEMENT, MethodTag.PROGRESS})
    MoveOutcome tick(@InfoParam(ParamTag.SUBJECT) EntitySnapshot body);
    @Override void close();
}
