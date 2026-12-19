package mcbot.platform.api.world.entities.domain;

import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class WorldEntitiesQueryResult implements BasicResult {
    @InfoParam(ParamTag.COLLECTION)
    @NonNull List<WorldEntityRefEntry> entries = new ArrayList<>();
}