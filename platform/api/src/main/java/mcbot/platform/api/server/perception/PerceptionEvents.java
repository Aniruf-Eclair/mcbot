package mcbot.platform.api.server.perception;

import static mcbot.common.information.enums.MethodTag.*;
import static mcbot.common.information.enums.ParamTag.*;

import mcbot.common.domain.VecCoords;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.platform.api.server.perception.domain.PerceptionFact.*;

/** Session-bound callbacks on the server thread. No event is a live entity or a reusable action reference. */
@FunctionalInterface
public interface PerceptionEvents {
    Subscription subscribe(Listener listener);

    interface Subscription extends AutoCloseable {
        @Override void close();
    }

    interface Listener {
        /** Gate external events by the observer's field before spending a native visibility ray. */
        @InfoMethod({VISION, ASSESSMENT})
        boolean watches(@InfoParam(SUBJECT) Pose pose, @InfoParam(POSITION) VecCoords point);

        @InfoMethod({SOUND, EVENT})
        void sound(@InfoParam(EVIDENCE) Sound sound);

        @InfoMethod({VITAL, EVENT})
        void damage(@InfoParam(EVIDENCE) Damage damage);

        @InfoMethod({ITEM, EVENT})
        void item(@InfoParam(EVIDENCE) Item item);

        @InfoMethod({BLOCK, EVENT})
        void block(@InfoParam(EVIDENCE) BlockChange block);

        @InfoMethod({ENVIRONMENT, EVENT})
        void limited(@InfoParam(SUBJECT) Pose pose);
    }
}
