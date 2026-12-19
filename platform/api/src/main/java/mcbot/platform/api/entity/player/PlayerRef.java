package mcbot.platform.api.entity.player;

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
 * Handle to an online player <em>other than</em> the current {@link mcbot.platform.api.aniruf.AnirufRef}.
 * {@code player} and {@code aniruf} are disjoint at the API layer ({@code player ⊂ entity}, {@code aniruf ⊂ entity},
 * {@code player ∩ aniruf = ∅}).
 */
@Value
@Accessors(fluent = true)
@AllArgsConstructor
public final class PlayerRef {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    @NonNull EntityRef entity;

    @InfoMethod({MethodTag.PLAYER, MethodTag.STATE})
    public UUID uuid() {
        return entity.uuid();
    }

    @InfoMethod({MethodTag.PLAYER, MethodTag.STATE})
    public String dimensionKey() {
        return entity.dimensionKey();
    }
}