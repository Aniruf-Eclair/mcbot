package mcbot.platform.api.aniruf;

import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.Value;
import lombok.experimental.Accessors;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/**
 * Handle to the entity mcbot currently controls (the {@code aniruf}). Not a {@link
 * mcbot.platform.api.entity.player.PlayerRef}; at the API layer {@code aniruf} and {@code player} are disjoint.
 */
@Value
@Accessors(fluent = true)
@AllArgsConstructor
public final class AnirufRef {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull EntityRef entity;

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public UUID uuid() {
        return entity.uuid();
    }

    @InfoMethod({MethodTag.SELF, MethodTag.STATE})
    public String dimensionKey() {
        return entity.dimensionKey();
    }
}