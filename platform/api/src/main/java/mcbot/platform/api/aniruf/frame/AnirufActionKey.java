package mcbot.platform.api.aniruf.frame;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/**
 * Stable identity for one orthogonal action slot in {@link AnirufActionFrame}.
 *
 * <p>{@link #phase()} defines commit order (lower runs first). Built-in keys live in
 * {@link AnirufActionKeys}; extension modules may define additional keys and register them via
 * {@link AnirufActionKeyRegistry} (unique {@link #id()} required).
 *
 * @param <P> param type accepted by {@link #put(AnirufActionKey, Object)} for this key
 */
public interface AnirufActionKey<P> {

    /** Unique stable id (e.g. {@code "aniruf.action.look"}). */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    String id();

    /** Commit order; built-in keys use 10, 20, … 70. */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    int phase();

    /** Expected param class for type-safe {@link AnirufActionFrame#put}. */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    Class<P> paramType();

    /** Invoked during {@link AnirufActionFrame#commit} when this key is present in the frame map. */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void commit(AnirufAccessPorts ports, @InfoParam(ParamTag.GOAL) P param);
}