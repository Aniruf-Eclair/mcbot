package mcbot.agent.ui;

import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import mcbot.agent.catalog.AgentCatalogDocuments;
import mcbot.agent.catalog.domain.AgentCatalogDocument;
import mcbot.agent.catalog.ModelContextWindow;
import mcbot.agent.provider.domain.TokenUsage;
import mcbot.agent.runtime.port.PublicChatUsage;

/** One world's shared indicator. Only the server thread changes the displayed text. */
@RequiredArgsConstructor
public final class AgentContextHud implements PublicChatUsage {
    private final Executor server;
    private final Consumer<String> display;
    @Getter private volatile long revision;
    @Getter private String label = "";
    private String sampledModel;
    private long sampledRevision;

    /** Called on the serial query lane. Local catalog edits take effect at the next query. */
    @Override
    public Consumer<TokenUsage> observe(long ticket, AgentCatalogDocument catalog) {
        var selection = AgentCatalogDocuments.selectedModel(catalog);
        int window = ModelContextWindow.tokensForSelection(selection);
        if (sampledModel != null && sampledRevision == ticket && !selection.equals(sampledModel)) {
            sampledModel = null;
            post(ticket, "");
        }
        return usage -> {
            if (ticket != revision || usage == null || usage.getInputTokens() == null) return;
            int input = usage.getInputTokens();
            if (input < 0 || (usage.getTotalTokens() != null && usage.getTotalTokens() < input)) return;
            sampledModel = selection;
            sampledRevision = ticket;
            post(ticket, format(input, window));
        };
    }

    static String format(int input, int window) {
        double percent = Math.min(100.0, input * 100.0 / window);
        return "上下文 " + (percent > 0 && percent < 0.1 ? "<0.1%" : String.format(Locale.ROOT, "%.1f%%", percent));
    }

    private void post(long ticket, String text) {
        if (ticket != revision) return;
        try {
            server.execute(() -> {
                if (ticket == revision) show(text);
            });
        } catch (RejectedExecutionException stopping) {
            // The world is closing. A missing HUD update must not fail a model response.
        }
    }

    /** Invalidate queued samples as well as replies that are still in flight. */
    public void clear() {
        revision++;
        show("");
    }

    private void show(String text) {
        if (label.equals(text)) return;
        label = text;
        display.accept(text);
    }
}
