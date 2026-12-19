package mcbot.agent.runtime.port;

import java.util.function.Consumer;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.provider.domain.TokenUsage;

/** Capture before loading the catalog so a concurrent model edit can retire the whole query's samples. */
public interface PublicChatUsage {
    long getRevision();
    Consumer<TokenUsage> observe(long ticket, AgentCatalogDocument catalog);
}
