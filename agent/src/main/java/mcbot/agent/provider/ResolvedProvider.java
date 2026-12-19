package mcbot.agent.provider;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import mcbot.agent.catalog.enums.AgentProvider;

@Getter
@RequiredArgsConstructor
public final class ResolvedProvider {
    private final AgentProvider provider;
    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final boolean thinkingEnabled;
    private final boolean imageInputEnabled;

    public ResolvedProvider(AgentProvider provider, String apiKey, String baseUrl, String model) {
        this(provider, apiKey, baseUrl, model, false, false);
    }
}
