package mcbot.platform.api.aniruf;

import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Opaque cancel token returned by {@link AnirufTickScheduler}. */
@Value
@Accessors(fluent = true)
public class AnirufTickHandle {
    @InfoParam(ParamTag.IDENTITY)
    int id;
}