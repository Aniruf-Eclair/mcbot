package mcbot.platform.api.entity;

import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

/** Loader-neutral handle to any world entity. */
@Value
@Accessors(fluent = true)
@AllArgsConstructor
public final class EntityRef {
    @InfoParam(ParamTag.IDENTITY)
    @NonNull UUID uuid;
    @InfoParam(ParamTag.DIMENSION)
    @NonNull String dimensionKey;
}