package mcbot.platform.api.entity;

import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Display identity sampled on the platform thread. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor(access = AccessLevel.PUBLIC)
public class EntityIdentity {
    @InfoParam(ParamTag.IDENTITY)
    @NonNull UUID uuid;
    @InfoParam(ParamTag.NAME)
    @NonNull String name;
    /** Registry id string, e.g. {@code minecraft:zombie}. */
    @InfoParam(ParamTag.TYPE)
    @NonNull String typeKey;
}