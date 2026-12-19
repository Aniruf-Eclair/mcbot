package mcbot.platform.api.aniruf.slice;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;
import mcbot.platform.api.aniruf.driver.AnirufTickDriver;

/** Factories for slice playback drivers. */
public final class AnirufSlicePlayers {

    private AnirufSlicePlayers() {}

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public static AnirufTickDriver play(AnirufSlicePlan plan) {
        return new AnirufSlicePlayer(plan);
    }
}