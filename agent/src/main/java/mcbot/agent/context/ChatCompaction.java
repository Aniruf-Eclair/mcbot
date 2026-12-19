package mcbot.agent.context;

import static mcbot.agent.context.constant.ChatLimits.*;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.ToIntFunction;
import lombok.RequiredArgsConstructor;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.constant.ChatConfigKeys;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatSummaryInput;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.RecallParam;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.common.config.ConfigSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Per-query budgets and projections. Only the immutable page crosses to the background lane. */
@RequiredArgsConstructor
public final class ChatCompaction {
    private static final Logger LOG = LoggerFactory.getLogger(ChatCompaction.class);
    private final PublicChatInput input;
    private final ConfigSnapshot config;
    private final Map<PublicChatTurn, ConversationWindow> costs = new IdentityHashMap<>();
    private final Map<PublicChatTurn, ConversationWindow> compactCosts = new IdentityHashMap<>();
    private int compactedTurns;
    private String measuredSummary = "";
    private int summaryTokens;
    private int summaryChars;

    public int triggerPercent() {
        return config.value(ChatConfigKeys.TRIGGER_PERCENT);
    }

    public int protectedTurns() {
        return config.value(ChatConfigKeys.PROTECTED_TURNS);
    }

    public int maxSummaryTokens() {
        return config.value(ChatConfigKeys.MAX_SUMMARY_TOKENS);
    }

    private int compactionTokens() {
        return input.getCompactionTokens() == null ? input.getHistoryTokens() : input.getCompactionTokens();
    }

    public void checkCancelled() throws InterruptedIOException {
        checkCancelled(input.getAborted());
    }

    static void checkCancelled(BooleanSupplier aborted) throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted() || aborted.getAsBoolean()) {
            throw new InterruptedIOException("Public chat cancelled");
        }
    }

    public boolean hasLiveBudget() {
        return input.getHistoryEntries() != null;
    }

    public int softTurnLimit() {
        return hasLiveBudget() ? QueryLimits.historyEntries(compactionTokens()) / 2 : MAX_TURNS;
    }

    public void compactedTurns(int count) {
        compactedTurns = count;
    }

    private int historyEntries() {
        return input.getHistoryEntries() == null ? QueryLimits.MAX_TRANSCRIPT_HISTORY_ENTRIES : input.getHistoryEntries();
    }

    public int pressure(List<PublicChatTurn> turns, String previous) {
        if (turns.size() < protectedTurns() + config.value(ChatConfigKeys.MIN_BATCH) || compactionTokens() <= 0) return 0;
        int visible = firstVisible(turns, previous);
        if (visible < 0 || turns.size() - visible < protectedTurns()) return 0;
        if (turns.size() >= softTurnLimit()) return PRIORITY_PERCENT;
        long total = summaryTokens;
        long chars = summaryChars;
        for (int i = 0; i < turns.size(); i++) {
            var measured = measure(turns.get(i), i < compactedTurns);
            total += measured.estimatedCost();
            chars += measured.estimatedChars();
        }
        long charPressure = hasLiveBudget()
                ? chars * triggerPercent() / QueryLimits.historyChars(compactionTokens())
                : chars * 100 / MAX_ACTIVE_CHARS;
        return (int) Math.max(total * 100 / compactionTokens(), charPressure);
    }

    /** Retain complete speech and outcomes. Only deploy a smaller projection if it clears the savings floor. */
    public int localPrefix(List<PublicChatTurn> turns, String previous) {
        int pressure = pressure(turns, previous);
        if (pressure >= triggerPercent()) return compactedTurns;
        int visible = firstVisible(turns, previous);
        if (visible < 0 || turns.size() - visible < protectedTurns()) return compactedTurns;
        long tokens = summaryTokens;
        for (int i = visible; i < turns.size(); i++) tokens += measure(turns.get(i), i < compactedTurns).estimatedCost();
        if (tokens * 100 < (long) compactionTokens() * LOCAL_TRIGGER_PERCENT) return compactedTurns;
        int last = turns.size() - Math.max(PROTECTED_TURNS, protectedTurns());
        if (last <= compactedTurns) return compactedTurns;
        int minimum = (compactionTokens() * LOCAL_SAVINGS_PERCENT + 99) / 100;
        int original = compactedTurns;
        int saved = 0;
        for (int i = Math.max(visible, original); i < last; i++) {
            saved += measure(turns.get(i), false).estimatedCost() - measure(turns.get(i), true).estimatedCost();
            if (saved < minimum) continue;
            // Newly admitted older history can consume savings; count the full projected suffix.
            compactedTurns = i + 1;
            int next = firstVisible(turns, previous);
            compactedTurns = original;
            if (next == visible) return i + 1;
            // If projection expands, evaluate the maximum usable prefix once more below.
            break;
        }
        if (saved < minimum) return original;
        compactedTurns = last;
        int next = firstVisible(turns, previous);
        long after = summaryTokens;
        if (next >= 0) {
            for (int i = next; i < turns.size(); i++) after += measure(turns.get(i), i < last).estimatedCost();
        }
        compactedTurns = original;
        return next >= 0 && tokens - after >= minimum ? last : original;
    }

    public int retirementCount(List<PublicChatTurn> turns) {
        int keep = 0;
        int suffix = 0;
        int chars = 0;
        int percent = config.value(ChatConfigKeys.TARGET_PERCENT);
        int target = compactionTokens() * percent / 100;
        int charTarget = hasLiveBudget() ? QueryLimits.historyChars(compactionTokens()) * percent / triggerPercent()
                : MAX_ACTIVE_CHARS;
        int batch = config.value(ChatConfigKeys.MIN_BATCH);
        for (int i = turns.size() - 1; i >= batch && keep < softTurnLimit() / 2; i--) {
            var cost = measure(turns.get(i), i < compactedTurns);
            if (keep >= protectedTurns() && (suffix + cost.estimatedCost() > target
                    || chars + cost.estimatedChars() > charTarget)) break;
            suffix += cost.estimatedCost();
            chars += cost.estimatedChars();
            keep++;
        }
        return turns.size() - keep;
    }

    /** Fit whole turns, including the summary-specific JSON and prompt, into one model call. */
    public PublicChatSummaryInput page(List<PublicChatTurn> turns, int count) {
        int available = Math.min(MAX_SUMMARY_INPUT_TOKENS,
                input.getSummaryInputTokens() == null ? compactionTokens() : input.getSummaryInputTokens());
        if (input.getSummaryPromptTokens() != null) available -= input.getSummaryPromptTokens();
        int low = fittingPrefix(turns, count, available);
        if (low == 0) return null;
        var prefix = List.copyOf(turns.subList(0, low));
        int before = prefix.stream().mapToInt(turn -> measure(turn, false).estimatedCost()).sum();
        // The item keys, source ID and verbatim quote can outweigh a short page's prose.
        int limit = Math.min(maxSummaryTokens(), Math.min(compactionTokens() / SUMMARY_BUDGET_DIVISOR,
                Math.max(MIN_SUMMARY_TOKENS, before / 2)));
        return limit > 0 ? new PublicChatSummaryInput(prefix, limit) : null;
    }

    /** Keep recovery pages conservative because later queries can use a different model. */
    public int recoveryPageSize(List<PublicChatTurn> turns, int count) {
        int available = RECOVERY_INPUT_TOKENS - maxSummaryTokens();
        return Math.max(1, fittingPrefix(turns, count, available));
    }

    private static int fittingPrefix(List<PublicChatTurn> turns, int count, int available) {
        int low = 0;
        int high = count;
        while (low < high) {
            int end = (low + high + 1) / 2;
            var message = PublicChatProjection.summaryMessage(turns.subList(0, end));
            if (ConversationWindow.estimateTokens(message) <= available) low = end;
            else high = end - 1;
        }
        return low;
    }

    public static SegmentSummary summarize(PublicChatSummaryInput page, ChatSummarizer model, ToIntFunction<String> estimate,
                                    BooleanSupplier aborted) {
        try {
            checkCancelled(aborted);
            var candidate = model.summarize(page);
            checkCancelled(aborted);
            if (SegmentSummaries.valid(candidate, page.getTurns())
                    && estimate.applyAsInt(candidate.getSummary()) <= page.getMaxTokens()) return candidate;
            LOG.info("Agent chat summary rejected reason=invalid turns={}", page.getTurns().size());
        } catch (IOException | RuntimeException failure) {
            LOG.info("Agent chat summary skipped reason={} turns={}",
                    failure.getClass().getSimpleName(), page.getTurns().size());
        }
        return null;
    }

    /** Give evidence only the space left after the selected suffix. Meter the nested, escaped envelope. */
    public RecallParam recallBudget(PublicChatLine player,
            String summary,
            List<PublicChatTurn> visible, int visibleCompactedTurns) {
        measureSummary(summary);
        int tokens = input.getHistoryTokens() - summaryTokens;
        int chars = (input.getHistoryChars() == null ? MAX_ACTIVE_CHARS : input.getHistoryChars()) - summaryChars;
        for (int i = 0; i < visible.size(); i++) {
            var cost = measure(visible.get(i), i < visibleCompactedTurns);
            tokens -= cost.estimatedCost();
            chars -= cost.estimatedChars();
        }
        if (tokens <= 0 || chars <= 0) return null;
        int availableChars = chars;
        var base = PublicChatProjection.current(player, summary, null, input.getSelf());
        var before = ConversationWindow.measure(List.of(base), null, null);
        return new RecallParam(player, Math.min(MAX_RECALL_TOKENS, tokens), json -> {
            var full = PublicChatProjection.current(player, summary, json, input.getSelf());
            var after = ConversationWindow.measure(List.of(full), null, null);
            return after.estimatedChars() - before.estimatedChars() > availableChars
                    ? Integer.MAX_VALUE : after.estimatedCost() - before.estimatedCost();
        });
    }

    /** At the high watermark, trim only this projection. A complete recent suffix still takes precedence. */
    public int firstVisible(List<PublicChatTurn> turns, String summary) {
        measureSummary(summary);
        int tokens = input.getHistoryTokens() - summaryTokens;
        int chars = (input.getHistoryChars() == null ? MAX_ACTIVE_CHARS : input.getHistoryChars()) - summaryChars;
        int softLimit = compactionTokens() * PROJECTION_PERCENT / 100 - summaryTokens;
        if (tokens < 0 || chars < 0) return -1;
        int index = turns.size();
        while (index > 0 && turns.size() - index < (historyEntries() - 1) / 2) {
            var projected = measure(turns.get(index - 1), index <= compactedTurns);
            tokens -= projected.estimatedCost();
            softLimit -= projected.estimatedCost();
            chars -= projected.estimatedChars();
            if (tokens < 0 || chars < 0 || (softLimit < 0 && turns.size() - index >= protectedTurns())) break;
            index--;
        }
        return index;
    }

    private void measureSummary(String summary) {
        if (measuredSummary.equals(summary)) return;
        measuredSummary = summary;
        summaryTokens = 0;
        summaryChars = 0;
        if (summary.isBlank()) return;
        var bare = PublicChatProjection.preview(input.getStampedLine(), "", input.getSelf());
        var full = PublicChatProjection.preview(input.getStampedLine(), summary, input.getSelf());
        var before = ConversationWindow.measure(List.of(bare), null, null);
        var after = ConversationWindow.measure(List.of(full), null, null);
        summaryTokens = after.estimatedCost() - before.estimatedCost();
        summaryChars = after.estimatedChars() - before.estimatedChars();
    }

    private ConversationWindow measure(PublicChatTurn turn, boolean compact) {
        return (compact ? compactCosts : costs).computeIfAbsent(turn,
                key -> ConversationWindow.measure(PublicChatProjection.history(key, compact), null, null));
    }

    public static int chars(PublicChatTurn turn) {
        return turn.getPlayer().getText().length() + turn.getAssistant().getText().length()
                + PublicChatActions.chars(turn);
    }
}
