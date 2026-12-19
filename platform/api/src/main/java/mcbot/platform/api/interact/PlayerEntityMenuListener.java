package mcbot.platform.api.interact;

import java.util.function.BooleanSupplier;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.interact.domain.PlayerEntityUseParam;

/** Synchronous pre-interaction callback. Return true to consume the use before native fallback. */
@FunctionalInterface
public interface PlayerEntityMenuListener {
    /** The server-only opener checks the live binding and reach before it opens a menu for this player. */
    @InfoMethod({MethodTag.INTERACTION, MethodTag.EVENT})
    boolean onUse(@InfoParam(ParamTag.GOAL) PlayerEntityUseParam use, BooleanSupplier open);
}
