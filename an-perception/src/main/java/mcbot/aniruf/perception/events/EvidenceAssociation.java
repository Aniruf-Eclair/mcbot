package mcbot.aniruf.perception.events;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufRef;
import mcbot.platform.api.entity.EntityRef;

/** Comparison key shared by passive sight and hearing within an already validated binding. */
public final class EvidenceAssociation {
    private EvidenceAssociation() {}

    @InfoMethod({MethodTag.ENTITY, MethodTag.OBSERVATION})
    public static String key(@InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE}) AnirufRef binding,
            @InfoParam({ParamTag.SOURCE, ParamTag.REFERENCE}) EntityRef entity) {
        if (entity == null) return null;
        String seed = System.identityHashCode(binding) + ":" + entity.uuid();
        return UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8)).toString();
    }
}
