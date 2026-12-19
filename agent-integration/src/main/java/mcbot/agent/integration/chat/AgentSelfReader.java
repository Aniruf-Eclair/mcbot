package mcbot.agent.integration.chat;

import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import mcbot.agent.context.domain.PublicChatSelfResult;
import mcbot.agent.context.enums.PublicChatBinding;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.aniruf.AnirufSession;
import mcbot.platform.api.entity.EntityRead;

/** World-local adapter. Called on the server thread once as a public exchange starts. */
@RequiredArgsConstructor
public final class AgentSelfReader implements Supplier<PublicChatSelfResult> {
    private static final int MAX_NAME_CHARS = 64;
    private static final int MAX_DIMENSION_CHARS = 128;

    private final AnirufSession session;
    private final EntityRead entities;

    @InfoMethod({MethodTag.SELF, MethodTag.OBSERVATION, MethodTag.STATE})
    @Override
    public PublicChatSelfResult get() {
        var body = session.bound().orElse(null);
        if (body == null) return new PublicChatSelfResult(PublicChatBinding.UNBOUND);
        var snapshot = entities.read(body.entity());
        if (snapshot == null || !snapshot.alive() || !snapshot.ref().equals(body.entity())
                || !body.uuid().equals(snapshot.identity().uuid()) || session.bound().orElse(null) != body) {
            return new PublicChatSelfResult(PublicChatBinding.UNAVAILABLE);
        }
        String name = snapshot.identity().name();
        String dimension = body.dimensionKey();
        var position = snapshot.placement().position();
        if (!valid(name, MAX_NAME_CHARS) || !valid(dimension, MAX_DIMENSION_CHARS)
                || !Double.isFinite(position.x()) || !Double.isFinite(position.y()) || !Double.isFinite(position.z())) {
            return new PublicChatSelfResult(PublicChatBinding.UNAVAILABLE);
        }
        var result = new PublicChatSelfResult(PublicChatBinding.BOUND);
        result.setName(name);
        result.setDimension(dimension);
        result.setPosition(position);
        result.setSampleTick(snapshot.placement().worldGameTime());
        return result;
    }

    @InfoMethod({MethodTag.SELF, MethodTag.OBSERVATION, MethodTag.STATE})
    private static boolean valid(String value, @InfoParam(ParamTag.CONSTRAINT) int limit) {
        return value.length() <= limit && !value.isBlank() && value.chars().noneMatch(Character::isISOControl);
    }
}
