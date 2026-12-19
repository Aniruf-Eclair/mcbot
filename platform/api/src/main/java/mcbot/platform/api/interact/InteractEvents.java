package mcbot.platform.api.interact;

import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.enums.MethodTag;

/**
 * Registers listeners for actor-side menu / container lifecycle signals published by the platform build.
 */
public interface InteractEvents {

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    void add(InteractListener listener);

    @InfoMethod({MethodTag.INTERACTION, MethodTag.STATE})
    void remove(InteractListener listener);
}