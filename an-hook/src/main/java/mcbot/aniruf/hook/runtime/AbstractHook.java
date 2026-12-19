package mcbot.aniruf.hook.runtime;

import mcbot.common.aniruf.AnirufParam;
import mcbot.aniruf.hook.exception.HookException;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Sole abstract base for concrete hooks. Package-private {@link #evaluate} and {@link #reset} are
 * for {@code HookDispatcher} only.
 */
public abstract class AbstractHook<P extends AnirufParam> {
    @InfoParam(ParamTag.IDENTITY)
    private final String id;
    private final Class<P> inputType;
    @InfoParam(ParamTag.DURATION)
    private final int cooldownFrames;

    protected AbstractHook(@InfoParam(ParamTag.IDENTITY) String id, Class<P> inputType,
            @InfoParam(ParamTag.DURATION) int cooldownFrames) {
        if (id == null || id.isEmpty()) {
            throw HookException.invalidArgument("hook id is required");
        }
        if (inputType == null) {
            throw HookException.invalidArgument("input type is required");
        }
        if (cooldownFrames < 0) {
            throw HookException.invalidArgument("cooldownFrames must be non-negative");
        }
        this.id = id;
        this.inputType = inputType;
        this.cooldownFrames = cooldownFrames;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public final String getId() {
        return id;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public final Class<P> getInputType() {
        return inputType;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public final int getCooldownFrames() {
        return cooldownFrames;
    }

    /** Package-private; only {@code HookDispatcher} in this package may schedule evaluation. */
    @InfoMethod({MethodTag.SELF, MethodTag.ASSESSMENT})
    final boolean evaluate(@InfoParam(ParamTag.EVIDENCE) P input) {
        return detect(input);
    }

    /** Package-private; only {@code HookDispatcher} in this package may reset hook state. */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    final void reset() {
        resetState();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    protected abstract boolean detect(@InfoParam(ParamTag.EVIDENCE) P input);

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    protected abstract void resetState();
}