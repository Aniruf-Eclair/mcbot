package mcbot.platform.api.aniruf;

import java.util.Optional;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.activity.AnirufActivityReader;
import mcbot.platform.api.aniruf.activity.AnirufActivityReaders;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;
import mcbot.platform.api.aniruf.driver.AnirufTickDrivers;
import mcbot.platform.api.entity.EntityRef;

/**
 * Binds and ticks the single {@link AnirufRef} for a world session. Implemented by the platform build;
 * {@code platform/forge} calls {@link #tick()} once per server tick while bound.
 */
public interface AnirufSession {
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    Optional<AnirufRef> bound();

    /**
     * Binds the controlled body by entity identity. Must not be issued as a {@link
     * mcbot.platform.api.entity.player.PlayerRef}.
     */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void bind(@InfoParam(ParamTag.REFERENCE) EntityRef controlledBody);

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void clear();

    /** Advance one server tick for the bound aniruf; no-op when unbound. */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    void tick();

    /** Replace per-tick action producer (e.g. slice player). {@link #clear()} resets to {@link AnirufTickDrivers#noOp()}. */
    void setTickDriver(AnirufTickDriver driver);

    /** Current tick driver; never {@code null}. */
    AnirufTickDriver tickDriver();

    /** Observes multi-tick activities on the bound body; no-op when unbound or unsupported. */
    default AnirufActivityReader activities() {
        return AnirufActivityReaders.none();
    }
}