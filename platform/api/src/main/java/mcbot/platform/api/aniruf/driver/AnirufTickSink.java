package mcbot.platform.api.aniruf.driver;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.aniruf.activity.AnirufActivitySink;
import mcbot.platform.api.aniruf.control.AnirufControlSink;
import mcbot.platform.api.aniruf.frame.AnirufActionFrame;

/**
 * Per-server-tick contribution surface: locomotion control, multi-tick activities, and pulse slots.
 *
 * <p>Drivers and slice cells write here; the platform session resolves control, runs activities, then
 * commits {@linkplain #pulses() pulse} keys only on {@link AnirufActionFrame}.
 */
public interface AnirufTickSink {

    /** Look / body-turn / jump slots for this tick (inert until commit). */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    AnirufActionFrame pulses();

    /** Session locomotion intent offers for this tick. */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    AnirufControlSink control();

    /** Dig / use / melee press activity requests for this tick. */
    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    AnirufActivitySink activity();
}