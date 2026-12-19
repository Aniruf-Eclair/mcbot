package mcbot.agent.session;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mcbot.agent.context.constant.ChatLimits.*;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;
import mcbot.agent.constant.QueryLimits;
import mcbot.agent.context.ChatCompaction;
import mcbot.agent.context.ChatConfig;
import mcbot.agent.context.ProtectionGroups;
import mcbot.agent.context.ProtectionInvocationKeys;
import mcbot.agent.context.PublicChatProjection;
import mcbot.agent.memory.RecallDiagnostics;
import mcbot.agent.memory.RecallOrchestrator;
import mcbot.agent.memory.domain.RecallSelectionDiagnostics;
import mcbot.agent.context.SegmentSummaries;
import mcbot.agent.context.TranscriptHistory;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.domain.ChatMessage;
import mcbot.agent.context.domain.Message;
import mcbot.agent.context.domain.PublicChatAction;
import mcbot.agent.context.domain.PublicChatInput;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatSummaryInput;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.context.domain.TextBlock;
import mcbot.agent.context.domain.TranscriptEntry;
import mcbot.agent.exception.AgentException;
import mcbot.agent.memory.ChatJournal;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.agent.protection.ContextProtection;
import mcbot.agent.context.ProtectedEvents;
import mcbot.agent.memory.domain.ChatArchiveIndex;
import mcbot.agent.memory.domain.ChatCheckpoint;
import mcbot.agent.session.domain.PublicChatFrame;
import mcbot.agent.task.ChatCompactionDispatcher;
import mcbot.common.config.ConfigSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Owned by one save's serial agent queue. The transcript remains the source of truth. */
public final class PublicChatSession {
    private static final Logger LOG = LoggerFactory.getLogger(PublicChatSession.class);
    private final TranscriptStore transcript;
    private final ChatJournal journal;
    private final ChatCompactionDispatcher compactions;
    private final ContextProtection protection;
    private final LongSupplier clock;
    private final LongSupplier wallClock;
    private int compactedTurns;
    private long localCompactedAt;
    private long localRetryAt;
    private int activeBytes;
    private int lastModelWindow;
    private boolean pendingQuietEligible;
    private final List<PublicChatTurn> turns = new ArrayList<>();
    private final ArrayDeque<String> echoKeys = new ArrayDeque<>();
    private final Set<String> skippedRepairs = new HashSet<>();
    private final ArrayDeque<String> deferredRepairs = new ArrayDeque<>();
    private Set<UUID> summaryPlayers = Set.of();
    private PublicChatFrame pending;
    private ChatCompaction pendingBudget;
    private List<ObservationSource> pendingCues = List.of();
    private String summary = "";
    private long through;
    private boolean loaded;
    private boolean storageFailed;
    private PublicChatSummaryInput inFlight;
    private long revision;
    private long retryAt;
    private int failures;
    private String activeToolQueryId;
    private int configProtectedTurns;
    private RecallSelectionDiagnostics lastRecallDiagnostics;

    /** Standalone replay has no owning queue, so it can archive locally but never starts provider work. */
    public PublicChatSession(TranscriptStore transcript) {
        this(transcript, null, new ContextProtection());
    }

    public PublicChatSession(TranscriptStore transcript, ChatCompactionDispatcher compactions) {
        this(transcript, compactions, new ContextProtection());
    }

    public PublicChatSession(TranscriptStore transcript, ChatCompactionDispatcher compactions,
                             ContextProtection protection) {
        this(transcript, compactions, protection, System::nanoTime);
    }

    PublicChatSession(TranscriptStore transcript, ChatCompactionDispatcher compactions, LongSupplier clock) {
        this(transcript, compactions, new ContextProtection(), clock);
    }

    PublicChatSession(TranscriptStore transcript, ChatCompactionDispatcher compactions, LongSupplier clock,
                      LongSupplier wallClock) {
        this(transcript, compactions, new ContextProtection(), clock, wallClock);
    }

    PublicChatSession(TranscriptStore transcript, ChatCompactionDispatcher compactions, ContextProtection protection,
                      LongSupplier clock) {
        this(transcript, compactions, protection, clock, System::currentTimeMillis);
    }

    PublicChatSession(TranscriptStore transcript, ChatCompactionDispatcher compactions, ContextProtection protection,
                      LongSupplier clock, LongSupplier wallClock) {
        this.transcript = transcript;
        this.compactions = compactions;
        this.protection = protection == null ? new ContextProtection() : protection;
        this.clock = clock;
        this.wallClock = wallClock;
        journal = new ChatJournal(transcript);
    }

    public ContextProtection protection() {
        return protection;
    }

    public RecallSelectionDiagnostics lastRecallDiagnostics() {
        return lastRecallDiagnostics;
    }

    public void bindToolQuery(String queryId) {
        activeToolQueryId = queryId;
    }

    public void clearActiveToolQuery(String queryId) {
        if (queryId != null && queryId.equals(activeToolQueryId)) activeToolQueryId = null;
    }

    /** Begin persists the exact player line. An unanswered frame never enters the next prompt. */
    public PublicChatFrame begin(PublicChatInput input) throws IOException {
        return begin(input, ChatConfig.DEFAULTS);
    }

    public PublicChatFrame begin(
            PublicChatInput input,
            ConfigSnapshot config) throws IOException {
        ChatConfig.validate(config);
        var budget = new ChatCompaction(input, config);
        budget.checkCancelled();
        configProtectedTurns = budget.protectedTurns();
        pending = null;
        pendingBudget = null;
        pendingCues = List.of();
        restore(budget);
        if (!turns.isEmpty()) {
            protection.refreshRecentLease(turns, budget.protectedTurns());
        }
        budget.compactedTurns(compactedTurns);
        int window = budget.hasLiveBudget() && input.getCompactionTokens() != null ? input.getCompactionTokens() : 0;
        boolean downgraded = window > 0 && window < lastModelWindow;
        // A temporary model switch can narrow the prompt without retiring durable history.
        if (!downgraded) schedule(budget, input);
        budget.compactedTurns(compactedTurns);
        // A page-wide brief cannot separate several players' statements. Prefer attributed quotes then.
        String carry = summaryPlayers.isEmpty() || (summaryPlayers.size() == 1 && input.getPlayerUuid() != null
                && summaryPlayers.contains(input.getPlayerUuid())) ? summary : "";
        int first = budget.firstVisible(turns, carry);
        if (first < 0 || (first > 0 && turns.size() - first < budget.protectedTurns())) {
            // Give the latest turns priority when switching to a smaller model.
            first = budget.firstVisible(turns, "");
            carry = "";
        }
        first = clampVisibleForProtectionLeases(turns, first);
        budget.checkCancelled();
        var prewritten = input.getPrewrittenUser();
        TranscriptEntry row;
        if (prewritten != null) {
            row = prewritten;
            through = transcript.size();
            if (!echoesPlayer(input.getStampedLine())) remember(input.getStampedLine());
        } else {
            row = transcript.appendPublic(new Message(UUID.randomUUID().toString(), "user",
                    List.of(new TextBlock(input.getStampedLine()))), input.getPlayerUuid());
            through = transcript.size();
            remember(input.getStampedLine());
        }
        var player = line(row, input.getStampedLine());
        var visible = List.copyOf(turns.subList(first, turns.size()));
        int visibleCompacted = Math.max(0, compactedTurns - first);
        String recalled = recall(budget, player, carry, visible, visibleCompacted);
        budget.checkCancelled();
        pendingBudget = budget;
        pendingQuietEligible = budget.hasLiveBudget() && !downgraded;
        lastModelWindow = window;
        pending = new PublicChatFrame(player, carry, visible, recalled, visibleCompacted);
        return pending;
    }

    private String recall(ChatCompaction budget,
            PublicChatLine player,
            String carry,
            List<PublicChatTurn> visible, int visibleCompacted) {
        var request = budget.recallBudget(player, carry, visible, visibleCompacted);
        if (request == null) {
            lastRecallDiagnostics = emptyRecallDiagnostics();
            return "";
        }
        try {
            var contextEventIds = visibleContextEventIds(visible);
            var protectionEventIds = protection.aggregateEventIds();
            long generation = protection.sessionGeneration();
            if (!loaded) {
                var saved = journal.restore();
                if (saved != null && saved.getProtectionSessionGeneration() != null) {
                    generation = saved.getProtectionSessionGeneration();
                }
            }
            var pool = RecallOrchestrator.candidates(journal, request.getCurrent(), generation, request);
            pool = RecallEnvelopeMeter.attachTokenEstimates(pool, request);
            var selection = RecallOrchestrator.select(pool, request, contextEventIds, protectionEventIds);
            lastRecallDiagnostics = selection.getDiagnostics();
            RecallDiagnostics.log(generation, lastRecallDiagnostics);
            return RecallHistoryProjection.render(request, selection);
        } catch (IOException | RuntimeException unavailable) {
            LOG.warn("Agent chat recall unavailable: {}", unavailable.toString());
            lastRecallDiagnostics = emptyRecallDiagnostics();
            return "";
        }
    }

    private static RecallSelectionDiagnostics emptyRecallDiagnostics() {
        return new RecallSelectionDiagnostics(0, 0, 0, 0, 0, 0, 0);
    }

    private static Set<String> visibleContextEventIds(List<PublicChatTurn> visible) {
        if (visible == null || visible.isEmpty()) return Set.of();
        var ids = new HashSet<String>();
        for (PublicChatTurn turn : visible) {
            if (turn != null) ids.addAll(ProtectedEvents.eventIdsForTurn(turn));
        }
        return Collections.unmodifiableSet(ids);
    }

    /** Compare the full reply before applying any display truncation. */
    public boolean echoesPlayer(String reply) {
        String key = echoKey(reply);
        return !key.isEmpty() && echoKeys.contains(key);
    }

    public void accept(PublicChatFrame frame,
            String reply) throws IOException {
        accept(frame, reply, List.of());
    }

    public void accept(
            PublicChatFrame frame,
            String reply,
            List<PublicChatAction> actions) throws IOException {
        finish(frame, reply, false, actions);
    }

    /** No valid public reply followed execution. The original player request stays local. */
    public void acceptActions(
            PublicChatFrame frame,
            List<PublicChatAction> actions) throws IOException {
        finish(frame, "", false, actions);
    }

    public void acceptSilence(PublicChatFrame frame) throws IOException {
        finish(frame, "", true, List.of());
    }

    private void finish(
            PublicChatFrame frame,
            String reply, boolean silent,
            List<PublicChatAction> actions)
            throws IOException {
        // Server-thread player lines may be pre-appended behind this frame while it is unanswered.
        if (frame == null || frame != pending || transcript.size() < through) {
            throw AgentException.invalidArgument("Stale chat frame");
        }
        if (actions == null) throw AgentException.invalidArgument("Missing public action outcomes");
        pending = null;
        var budget = pendingBudget;
        pendingBudget = null;
        budget.checkCancelled();
        boolean actionsOnly = !silent && (reply == null || reply.isBlank() || echoesPlayer(reply));
        if (actionsOnly && actions.isEmpty()) return;
        String role = actionsOnly ? TranscriptStore.PUBLIC_ACTIONS : silent ? TranscriptStore.PUBLIC_SILENCE : "assistant";
        List<TextBlock> content = silent || actionsOnly ? List.of() : List.of(new TextBlock(reply));
        var row = transcript.appendPublicOutcome(new Message(UUID.randomUUID().toString(), role, content), actions);
        protection.releaseToolQuery(activeToolQueryId);
        if (!pendingCues.isEmpty()) {
            journal.rememberObservations(protection.sessionGeneration(), pendingCues);
            pendingCues = List.of();
        }
        activeToolQueryId = null;
        through = transcript.size();
        var turn = new PublicChatTurn(frame.getCurrent(), line(row, actionsOnly ? "" : reply), silent,
                row.getActions(), actionsOnly);
        turns.add(turn);
        activeBytes += ChatJournal.turnBytes(turn);
        remember(null);
        if (overLimit(budget, budget.hasLiveBudget() ? 0 : rawChars())) recover(budget);
        if (!storageFailed) {
            var saved = snapshot(summary, turns, compactedTurns, localCompactedAt);
            if (journal.checkpoint(saved) && compactions != null && actions.isEmpty()
                    && pendingQuietEligible && inFlight == null) {
                scheduleQuietly(budget, saved);
            }
        }
    }

    public void stageObservations(PublicChatFrame frame,
                                  List<ObservationSource> cues) {
        if (frame != null && frame == pending) pendingCues = List.copyOf(cues);
    }

    public List<MemoryImpression> impressions() {
        long generation = protection.sessionGeneration();
        if (!loaded) {
            var saved = journal.restore();
            if (saved != null && saved.getProtectionSessionGeneration() != null) {
                generation = saved.getProtectionSessionGeneration();
            }
        }
        return journal.impressions(generation);
    }

    /** Newest first. Reading original dialogue is an explicit operation outside model replay. */
    public List<ChatArchiveIndex.Entry> archives(int offset,
            int limit) throws IOException {
        if (!loaded) journal.restore();
        return journal.list(offset, limit);
    }

    public List<PublicChatTurn> readArchive(String id) throws IOException {
        if (!loaded) journal.restore();
        return journal.read(id);
    }

    public List<ChatMessage> conversationSnapshotForProtection(
            List<ChatMessage> conversation, PublicChatFrame frame) {
        if (conversation == null) return List.of();
        Set<String> mandatory = ProtectionGroups.expandEventIds(
                protection.aggregateMandatoryEventIds(), conversation);
        if (mandatory.isEmpty()) return conversation;
        var inConversation = wireEventIds(conversation);
        var missing = new HashSet<String>();
        for (String id : mandatory) {
            if (!inConversation.contains(id)) missing.add(id);
        }
        if (missing.isEmpty()) return conversation;
        List<ChatMessage> recovered;
        try {
            recovered = recoverMessagesForEvents(missing, frame);
        } catch (IOException unavailable) {
            return conversation;
        }
        if (recovered.isEmpty()) return conversation;
        try {
            Map<String, Integer> eventOrder = wireEventOrderForProtection(frame);
            return mergeRecoveredWithConversation(recovered, conversation, eventOrder);
        } catch (IOException unavailable) {
            return conversation;
        }
    }

    /**
     * Union recovered and live rows in timeline order; skip live rows whose wire EventIds were already emitted.
     */
    static List<ChatMessage> mergeRecoveredWithConversation(
            List<ChatMessage> recovered,
            List<ChatMessage> conversation,
            Map<String, Integer> eventOrder) {
        var order = eventOrder == null ? Map.<String, Integer>of() : eventOrder;
        int convBase = order.values().stream().mapToInt(Integer::intValue).max().orElse(-1) + 1;
        var convIndex = new IdentityHashMap<ChatMessage, Integer>();
        if (conversation != null) {
            for (int i = 0; i < conversation.size(); i++) {
                ChatMessage row = conversation.get(i);
                if (row != null) convIndex.put(row, i);
            }
        }
        record Candidate(ChatMessage message, int tie) {}
        var candidates = new ArrayList<Candidate>();
        int tie = 0;
        if (recovered != null) {
            for (ChatMessage message : recovered) {
                if (message != null) candidates.add(new Candidate(message, tie++));
            }
        }
        if (conversation != null) {
            for (ChatMessage message : conversation) {
                if (message != null) candidates.add(new Candidate(message, tie++));
            }
        }
        candidates.sort((left, right) -> {
            int leftKey = timelineKey(left.message(), order, convIndex.getOrDefault(left.message(), -1), convBase);
            int rightKey = timelineKey(right.message(), order, convIndex.getOrDefault(right.message(), -1), convBase);
            if (leftKey != rightKey) return Integer.compare(leftKey, rightKey);
            return Integer.compare(left.tie(), right.tie());
        });
        var seen = new HashSet<String>();
        var merged = new ArrayList<ChatMessage>();
        for (Candidate candidate : candidates) {
            ChatMessage message = candidate.message();
            if (wireEventIdsFullySeen(message, seen)) continue;
            merged.add(message);
            trackWireEventIds(seen, message);
        }
        return merged;
    }

    private static int timelineKey(
            ChatMessage message, Map<String, Integer> order, int conversationIndex, int conversationBase) {
        Set<String> wire = message.getWireEventIds();
        if (wire != null && !wire.isEmpty()) {
            int min = Integer.MAX_VALUE;
            for (String id : wire) {
                Integer mapped = order.get(id);
                if (mapped != null) min = Math.min(min, mapped);
            }
            if (min != Integer.MAX_VALUE) return min;
        }
        for (String key : ProtectionInvocationKeys.keysInMessage(message)) {
            Integer mapped = order.get(key);
            if (mapped != null) return mapped;
        }
        if (conversationIndex >= 0) return conversationBase + conversationIndex;
        return Integer.MAX_VALUE;
    }

    /** EventId sequence from archives, live turns, then frame-only additions. */
    private Map<String, Integer> wireEventOrderForProtection(PublicChatFrame frame) throws IOException {
        if (!loaded) journal.restore();
        var order = new HashMap<String, Integer>();
        int seq = 0;
        try {
            for (var entry : archiveEntriesChronological()) {
                seq = indexTurnMessages(order, seq, readArchive(entry.getId()));
            }
        } catch (AgentException unavailable) {
            // No durable archive index in lightweight test sessions.
        }
        seq = indexTurnMessages(order, seq, turns);
        seq = indexTurnMessages(order, seq, frame == null ? List.of() : frame.getTurns());
        return order;
    }

    /** Newest-first index pages aggregated and exposed oldest-archive-first for timeline walks. */
    private List<ChatArchiveIndex.Entry> archiveEntriesChronological() throws IOException {
        var collected = new ArrayList<ChatArchiveIndex.Entry>();
        int offset = 0;
        while (true) {
            List<ChatArchiveIndex.Entry> page = archives(offset, MAX_INDEX_PAGE);
            if (page.isEmpty()) break;
            collected.addAll(page);
            offset += page.size();
            if (page.size() < MAX_INDEX_PAGE) break;
        }
        var chronological = new ArrayList<ChatArchiveIndex.Entry>(collected.size());
        for (int i = collected.size() - 1; i >= 0; i--) chronological.add(collected.get(i));
        return chronological;
    }

    private static int indexTurnMessages(Map<String, Integer> order, int seq, List<PublicChatTurn> source) {
        if (source == null || source.isEmpty()) return seq;
        for (PublicChatTurn turn : source) {
            if (turn == null) continue;
            for (ChatMessage row : PublicChatProjection.history(turn)) {
                if (row != null && row.getWireEventIds() != null) {
                    for (String id : row.getWireEventIds()) {
                        order.putIfAbsent(id, seq);
                    }
                }
                seq++;
            }
        }
        return seq;
    }

    private static void trackWireEventIds(Set<String> seen, ChatMessage message) {
        if (message.getWireEventIds() != null) seen.addAll(message.getWireEventIds());
    }

    private static boolean wireEventIdsFullySeen(ChatMessage message, Set<String> seen) {
        Set<String> wire = message.getWireEventIds();
        if (wire == null || wire.isEmpty()) return false;
        for (String id : wire) {
            if (!seen.contains(id)) return false;
        }
        return true;
    }

    /** Rebuild wire rows for protected EventIds that left the live conversation list. */
    public List<ChatMessage> recoverMessagesForEvents(
            Set<String> eventIds, PublicChatFrame frame) throws IOException {
        if (eventIds == null || eventIds.isEmpty()) return List.of();
        if (!loaded) journal.restore();
        var need = new HashSet<>(eventIds);
        var messages = new ArrayList<ChatMessage>();
        collectMessagesForEvents(need, messages, frame == null ? List.of() : frame.getTurns());
        if (!need.isEmpty()) collectMessagesForEvents(need, messages, turns);
        if (!need.isEmpty()) {
            try {
                for (var entry : archiveEntriesChronological()) {
                    if (need.isEmpty()) break;
                    collectMessagesForEvents(need, messages, readArchive(entry.getId()));
                }
            } catch (AgentException unavailable) {
                // No durable archive index in lightweight test sessions.
            }
        }
        return List.copyOf(messages);
    }

    private static Set<String> wireEventIds(List<ChatMessage> messages) {
        var ids = new HashSet<String>();
        if (messages == null) return ids;
        for (ChatMessage message : messages) {
            if (message == null || message.getWireEventIds() == null) continue;
            ids.addAll(message.getWireEventIds());
        }
        return ids;
    }

    private static void collectMessagesForEvents(
            Set<String> need, List<ChatMessage> messages, List<PublicChatTurn> source) {
        if (need.isEmpty() || source == null || source.isEmpty()) return;
        for (PublicChatTurn turn : source) {
            if (turn == null) continue;
            boolean match = false;
            for (String id : ProtectedEvents.eventIdsForTurn(turn)) {
                if (need.contains(id)) {
                    match = true;
                    break;
                }
            }
            if (!match) continue;
            for (ChatMessage row : PublicChatProjection.history(turn)) {
                messages.add(row);
                if (row.getWireEventIds() != null) need.removeAll(row.getWireEventIds());
            }
        }
    }

    private void restore(ChatCompaction budget) throws IOException {
        long size = transcript.size();
        if (!loaded || size < through) {
            var saved = journal.restore();
            revision++;
            turns.clear();
            echoKeys.clear();
            through = 0;
            summary = "";
            summaryPlayers = Set.of();
            skippedRepairs.clear();
            deferredRepairs.clear();
            storageFailed = false;
            compactedTurns = 0;
            localCompactedAt = 0;
            localRetryAt = 0;
            activeBytes = 0;
            lastModelWindow = 0;
            if (saved != null) {
                through = saved.getThrough();
                restoreBrief(saved);
                turns.addAll(saved.getTurns());
                activeBytes = turns.stream().mapToInt(ChatJournal::turnBytes).sum();
                compactedTurns = saved.getCompactedTurns() == null ? 0 : saved.getCompactedTurns();
                localCompactedAt = saved.getLocalCompactedAt() == null ? 0 : saved.getLocalCompactedAt();
                lastModelWindow = saved.getModelWindow() == null ? 0 : saved.getModelWindow();
                echoKeys.addAll(saved.getEchoKeys());
                if (saved.getProtectionLeases() != null && saved.getProtectionSessionGeneration() != null) {
                    protection.importLeases(saved.getProtectionLeases(), saved.getProtectionSessionGeneration());
                }
            }
            loaded = true;
        }
        int chars = budget.hasLiveBudget() ? 0 : rawChars();
        if (overLimit(budget, chars)) {
            recover(budget);
            chars = budget.hasLiveBudget() ? 0 : rawChars();
        }
        if (through == size) return;
        // Eager server-thread writes can queue several player lines before their replies; pair FIFO.
        var players = new ArrayDeque<PublicChatLine>();
        try (var cursor = transcript.cursor(through)) {
            while (cursor.advance()) {
                budget.checkCancelled();
                var row = cursor.entry();
                through = cursor.position();
                if (row == null || !row.isPublicChat() || row.getTool() != null) {
                    players.clear();
                    remember(null);
                    continue;
                }
                String text = row.getContent().stream().map(TextBlock::getText).collect(Collectors.joining("\n"));
                if ("user".equals(row.getRole()) && !text.isBlank()) {
                    players.addLast(line(row, text));
                    remember(text);
                    continue;
                }
                boolean silent = TranscriptStore.PUBLIC_SILENCE.equals(row.getRole());
                boolean actionsOnly = TranscriptStore.PUBLIC_ACTIONS.equals(row.getRole());
                boolean outcome = silent || actionsOnly || "assistant".equals(row.getRole());
                PublicChatLine player = outcome ? players.pollFirst() : null;
                if (player != null && (silent || actionsOnly
                        || ("assistant".equals(row.getRole()) && !text.isBlank() && !echoesPlayer(text)))) {
                    var pair = new PublicChatTurn(player, line(row, text), silent, row.getActions(), actionsOnly);
                    turns.add(pair);
                    activeBytes += ChatJournal.turnBytes(pair);
                    if (!budget.hasLiveBudget()) chars += ChatCompaction.chars(pair);
                }
                if (!outcome) players.clear();
                remember(null);
                if (overLimit(budget, chars)) {
                    recover(budget);
                    chars = budget.hasLiveBudget() ? 0 : rawChars();
                }
            }
        } catch (IOException | RuntimeException failure) {
            loaded = false;
            throw failure;
        }
    }

    private void restoreBrief(ChatCheckpoint saved) {
        if (!SegmentSummaries.safeBrief(saved.getSummary())) return;
        String source = saved.getSummaryArchive();
        if (source == null) {
            // Plain-text checkpoints predate structured pages and player identity.
            summary = saved.getSummary();
            return;
        }
        try {
            var page = journal.read(source);
            var segment = journal.summary(source, page);
            if (segment == null || !saved.getSummary().equals(segment.getSummary())) return;
            summaryPlayers = players(page);
            summary = segment.getSummary();
        } catch (IOException | RuntimeException damaged) {
            LOG.warn("Agent chat skipped damaged summary source");
        }
    }

    private static Set<UUID> players(List<PublicChatTurn> page) {
        var players = new HashSet<UUID>();
        for (var turn : page) {
            UUID id = turn.getPlayer().getPlayerUuid();
            if (id != null) players.add(id);
        }
        return players;
    }

    private boolean overLimit(ChatCompaction budget, int chars) {
        if (activeBytes > MAX_ACTIVE_CHECKPOINT_BYTES || turns.size() >= MAX_STORED_TURNS) return true;
        return !budget.hasLiveBudget() && (turns.size() >= 2 * MAX_TURNS || chars > 2 * MAX_ACTIVE_CHARS);
    }

    private int rawChars() {
        return turns.stream().mapToInt(ChatCompaction::chars).sum();
    }

    /** Bound both legacy imports and a growing tail while a request is slow, cancelled or failing. */
    private void recover(ChatCompaction budget) {
        int removable = turns.size() - ProtectedEvents.minKeptTurns(
                turns, protection.aggregateCompactionEventIds(), budget.protectedTurns());
        if (removable <= 0) return;
        int count = removable;
        int bytes = activeBytes;
        for (int i = 0; i < turns.size() && bytes > MAX_ACTIVE_CHECKPOINT_BYTES; i++) {
            bytes -= ChatJournal.turnBytes(turns.get(i));
            count = Math.max(count, i + 1);
        }
        count = Math.min(count, turns.size());
        count = Math.min(count, ProtectedEvents.maxArchivablePrefix(
                turns, protection.aggregateCompactionEventIds(), budget.protectedTurns()));
        if (count <= 0) return;
        recover(budget, count);
    }

    private void recover(ChatCompaction budget,
            int count) {
        while (count > 0 && !storageFailed) {
            int size = budget.recoveryPageSize(turns, count);
            int active = turns.size();
            archive(List.copyOf(turns.subList(0, size)), null, budget.protectedTurns());
            int removed = active - turns.size();
            if (removed <= 0) break;
            count -= removed;
        }
        if (storageFailed) {
            // With no published index, a reopen replays raw lines. Never checkpoint this in-memory eviction.
            removePrefixExact(Math.min(count, ProtectedEvents.maxArchivablePrefix(
                    turns, protection.aggregateCompactionEventIds(), budget.protectedTurns())));
            revision++;
        }
    }

    private void scheduleQuietly(ChatCompaction budget,
            ChatCheckpoint saved) {
        long now = wallClock.getAsLong();
        if (storageFailed || now < localRetryAt
                || (localCompactedAt != 0 && now - localCompactedAt < LOCAL_COOLDOWN_MILLIS)) return;
        long version = revision;
        int previous = compactedTurns;
        compactions.submitIdle(() -> {
            budget.compactedTurns(previous);
            int prefix = budget.localPrefix(saved.getTurns(), saved.getSummary());
            return prefix <= previous ? null : () -> commitQuietly(budget, prefix, version, saved);
        });
    }

    private void commitQuietly(ChatCompaction budget,
            int prefix, long version, ChatCheckpoint saved) {
        long position = saved.getThrough();
        if (!loaded || storageFailed || inFlight != null || pending != null || version != revision
                || position != through) return;
        long now = wallClock.getAsLong();
        try {
            budget.checkCancelled();
            if (transcript.size() != position) return;
            var compact = snapshot(summary, turns, prefix, now);
            if (!saved.getBoundary().equals(compact.getBoundary())) return;
            if (journal.checkpoint(compact)) {
                compactedTurns = prefix;
                localCompactedAt = now;
                revision++;
                LOG.info("Agent chat local projection compacted prefix={} active={}", prefix, turns.size());
            } else {
                localRetryAt = now + LOCAL_COOLDOWN_MILLIS;
            }
        } catch (IOException | RuntimeException unavailable) {
            localRetryAt = now + LOCAL_COOLDOWN_MILLIS;
        }
    }

    private void schedule(
            ChatCompaction budget,
            PublicChatInput input) throws IOException {
        if (storageFailed || inFlight != null || (failures > 0 && clock.getAsLong() - retryAt < 0)) return;
        int pressure = budget.pressure(turns, summary);
        boolean compress = pressure >= budget.triggerPercent();
        budget.checkCancelled();
        if (compactions == null || input.getSummarizer() == null) {
            if (compress) recover(budget, budget.retirementCount(turns));
            return;
        }
        String repair = compress ? null : nextRepair();
        PublicChatSummaryInput page;
        if (compress) {
            page = budget.page(turns, budget.retirementCount(turns));
            if (page == null) {
                // Even one turn is too large. Preserve it verbatim; never split a player/assistant pair.
                archive(List.of(turns.get(0)), null, budget.protectedTurns());
                return;
            }
        } else {
            if (repair == null) return;
            page = repairPage(budget, repair);
            if (page == null) return;
        }
        long version = revision;
        long position = through;
        String boundary = ChatJournal.digest(transcript.boundary(position));
        var model = input.getSummarizer();
        var estimate = input.getEstimate();
        var aborted = input.getAborted();
        inFlight = page;
        compactions.submit(pressure >= PRIORITY_PERCENT, () -> {
            var candidate = ChatCompaction.summarize(page, model, estimate, aborted);
            return () -> complete(page, candidate, repair, version, position, boundary, aborted, budget.softTurnLimit());
        });
    }

    private String nextRepair() {
        String fresh = journal.pendingSummary(skippedRepairs);
        return fresh == null ? deferredRepairs.pollFirst() : fresh;
    }

    /** Inspect at most one pending page per query. A partial page cannot produce a complete index. */
    private PublicChatSummaryInput repairPage(ChatCompaction budget,
            String id) {
        try {
            var original = journal.read(id);
            var page = budget.page(original, original.size());
            if (page != null && page.getTurns().size() == original.size()) return page;
        } catch (IOException | RuntimeException damaged) {
            LOG.warn("Agent chat skipped damaged pending page");
        }
        skippedRepairs.add(id);
        return null;
    }

    /** Owner lane only. The snapshot covers the original prefix, never the tail added during HTTP. */
    private void complete(PublicChatSummaryInput page, SegmentSummary candidate, String repair, long version,
            long position,
                          String boundary, BooleanSupplier aborted, int softTurnLimit) {
        if (inFlight != page) return;
        inFlight = null;
        var older = page.getTurns();
        if (aborted.getAsBoolean() || version != revision || !loaded || storageFailed) return;
        if (repair == null && (turns.size() < older.size() || !older.equals(turns.subList(0, older.size())))) return;
        try {
            if (position > through || transcript.size() != through
                    || !boundary.equals(ChatJournal.digest(transcript.boundary(position)))) return;
        } catch (IOException | RuntimeException invalidated) {
            return;
        }
        if (aborted.getAsBoolean()) return;
        if (repair != null) {
            try {
                // Re-read and verify the content-addressed original before publishing its digest only.
                if (candidate != null && journal.completeSummary(repair, candidate)) {
                    skippedRepairs.remove(repair);
                    failures = 0;
                    return;
                }
            } catch (IOException | RuntimeException unavailable) {
                LOG.warn("Agent chat summary repair unavailable");
            }
            // One retry after backoff, behind every untried page. Damaged/oversized pages never get queued.
            if (skippedRepairs.add(repair)) deferredRepairs.addLast(repair);
            candidate = null;
        }
        if (candidate == null) {
            retryAt = clock.getAsLong() + TimeUnit.SECONDS.toNanos((long) SUMMARY_RETRY_SECONDS << failures);
            failures = Math.min(failures + 1, MAX_BACKOFF_STEPS);
            // Do not replace useful memory. Retry the intact prefix after backoff.
            if (repair != null || !summary.isBlank() || turns.size() < softTurnLimit) return;
        } else {
            failures = 0;
        }
        if (!aborted.getAsBoolean()) archive(older, candidate, configProtectedTurns);
    }

    private void archive(
            List<PublicChatTurn> older,
            SegmentSummary candidate,
            int protectedTurnsConfig) {
        if (storageFailed) return;
        int removable = Math.min(older.size(), ProtectedEvents.maxArchivablePrefix(
                turns, protection.aggregateCompactionEventIds(), protectedTurnsConfig));
        if (removable <= 0) return;
        if (candidate != null && removable < older.size()) candidate = null;
        var archiving = List.copyOf(older.subList(0, removable));
        String next = candidate == null ? summary : candidate.getSummary();
        var kept = turns.subList(removable, turns.size());
        try {
            journal.archive(archiving, snapshot(next, kept, Math.max(0, compactedTurns - removable), localCompactedAt),
                    candidate);
        } catch (IOException | RuntimeException failure) {
            storageFailed = true;
            LOG.warn("Agent chat archive unavailable, keeping transcript recovery");
            return;
        }
        removePrefixExact(removable);
        journal.retainPending(skippedRepairs);
        deferredRepairs.retainAll(skippedRepairs);
        revision++;
        summary = next;
        if (candidate != null) summaryPlayers = players(archiving);
        LOG.info("Agent chat compaction mode={} turns={} active={}",
                candidate == null ? "local" : "model", removable, turns.size());
    }

    private void removePrefixExact(int count) {
        if (count <= 0) return;
        var removed = turns.subList(0, count);
        activeBytes -= removed.stream().mapToInt(ChatJournal::turnBytes).sum();
        removed.clear();
        compactedTurns = Math.max(0, compactedTurns - count);
    }

    private ChatCheckpoint snapshot(
            String text,
            List<PublicChatTurn> active, int compacted, long compactedAt)
            throws IOException {
        var saved = new ChatCheckpoint(through, ChatJournal.digest(transcript.boundary(through)),
                journal.lastId(), text, List.copyOf(active), List.copyOf(echoKeys));
        saved.setSummaryArchive(journal.summaryArchive());
        saved.setCompactedTurns(compacted == 0 ? null : compacted);
        saved.setLocalCompactedAt(compactedAt == 0 ? null : compactedAt);
        saved.setModelWindow(lastModelWindow == 0 ? null : lastModelWindow);
        saved.setProtectionSessionGeneration(protection.sessionGeneration());
        saved.setProtectionLeases(protection.exportLeases());
        return saved;
    }

    private void remember(String player) {
        if (echoKeys.size() == QueryLimits.MAX_TRANSCRIPT_HISTORY_ENTRIES) echoKeys.removeFirst();
        echoKeys.addLast(player == null ? "" : echoKey(player));
    }

    private int clampVisibleForProtectionLeases(List<PublicChatTurn> turns, int first) {
        var protectedIds = protection.aggregateCompactionEventIds();
        if (protectedIds == null || protectedIds.isEmpty()) return first;
        int earliest = turns.size();
        for (int index = 0; index < turns.size(); index++) {
            var ids = ProtectedEvents.eventIdsForTurn(turns.get(index));
            for (String id : ids) {
                if (protectedIds.contains(id)) {
                    earliest = Math.min(earliest, index);
                    break;
                }
            }
        }
        if (earliest >= turns.size()) return first;
        return Math.min(first, earliest);
    }

    private static String echoKey(String text) {
        String stamped = TranscriptHistory.PublicChat.playerLine(text);
        return stamped == null ? "" : ChatJournal.digest(stamped.getBytes(UTF_8));
    }

    private static PublicChatLine line(TranscriptEntry row, String text) {
        return "user".equals(row.getRole())
                ? PublicChatProjection.playerLine(row.getUuid(), row.getRecordedAt(), text, row.getPlayerUuid())
                : new PublicChatLine(row.getUuid(), row.getRecordedAt(), null, text);
    }
}
