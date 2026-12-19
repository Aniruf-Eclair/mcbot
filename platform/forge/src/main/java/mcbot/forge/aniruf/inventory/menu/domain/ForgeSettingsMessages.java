package mcbot.forge.aniruf.inventory.menu.domain;

import java.util.UUID;
import lombok.Data;
import lombok.ToString;
import mcbot.common.basic.BasicParam;
import mcbot.common.basic.BasicResult;

public final class ForgeSettingsMessages {
    private ForgeSettingsMessages() {}

    public interface Request extends BasicParam {
        UUID getRequest();
    }

    public interface Reply extends BasicResult {
        UUID getRequest();
    }

    @Data
    public static final class Open implements Request {
        private final UUID request;
        private final Integer container;
        private final Integer companion;
    }

    @Data
    public static final class Save implements Request {
        private final UUID request;
        private final Integer attempt;
        @ToString.Exclude private final byte[] changes;
    }

    @Data
    public static final class Exit implements Request {
        private final UUID request;
        private final boolean reopen;
    }

    @Data
    public static final class View implements Reply {
        private final UUID request;
        @ToString.Exclude private final byte[] view;
    }

    @Data
    public static final class Saved implements Reply {
        private final UUID request;
        private final Integer attempt;
        private final Integer result;
        @ToString.Exclude private final byte[] fresh;
    }

    @Data
    public static final class Expired implements Reply {
        private final UUID request;
    }
}
