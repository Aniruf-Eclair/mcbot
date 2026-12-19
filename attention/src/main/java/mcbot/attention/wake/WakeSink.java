package mcbot.attention.wake;

import mcbot.attention.wake.domain.WakeSignal;

/** Non-blocking emission port for wake sources. Implementations detach signals from any calling thread. */
public interface WakeSink {
    /** Emits a detached signal; must not block and must not read world state. */
    void emit(WakeSignal signal);
}
