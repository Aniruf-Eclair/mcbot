package mcbot.agent.memory;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mcbot.agent.memory.constant.MemoryLimits.INDEXED_SEGMENTS;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import mcbot.agent.context.PublicChatActions;
import mcbot.agent.context.SegmentSummaries;
import mcbot.agent.context.TranscriptStore;
import mcbot.agent.context.constant.ChatLimits;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.exception.AgentException;
import mcbot.agent.memory.domain.ChatArchiveIndex.Segment;
import mcbot.agent.memory.domain.ChatArchiveIndex;
import mcbot.agent.memory.domain.ChatCheckpoint;
import mcbot.agent.memory.domain.MemoryImpression;
import mcbot.agent.memory.domain.ObservationSource;
import mcbot.agent.storage.ChatFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Archive pages are immutable. Publishing the index also commits the new recovery point. */
public final class ChatJournal {
    private static final Logger LOG = LoggerFactory.getLogger(ChatJournal.class);
    private static final Gson GSON = PublicChatActions.codec().create();
    private static final int VERSION = 1;
    private final TranscriptStore transcript;
    private final ChatFiles files;
    private final ImpressionStore impressions;
    private final JournalImpressions projection;
    private List<ChatArchiveIndex.Entry> entries = List.of();
    private List<Segment> segments = List.of();
    private ChatCheckpoint archived;

    public ChatJournal(TranscriptStore transcript) {
        this.transcript = transcript;
        this.files = transcript.chatFiles();
        impressions = new ImpressionStore(files);
        projection = new JournalImpressions(impressions);
    }

    public void rememberObservations(long generation, List<ObservationSource> cues) {
        projection.observations(generation, cues);
    }

    public List<MemoryImpression> impressions(long generation) {
        return impressions.index().matchingGeneration(generation);
    }

    /** All persisted impressions eligible for cross-session recall (M3). */
    public List<MemoryImpression> recallEligibleImpressions() {
        return impressions.index().all();
    }

    public ChatCheckpoint restore() {
        impressions.restore();
        entries = List.of();
        archived = null;
        segments = List.of();
        try {
            var index = decode(files.index(), ChatArchiveIndex.class);
            var rows = List.copyOf(index.getEntries());
            var saved = index.getCheckpoint();
            if (valid(saved) && rows.get(rows.size() - 1).getId().equals(saved.getLatestArchive())) {
                entries = rows;
                archived = saved;
                restoreSegments(index.getSegments());
            }
        } catch (NoSuchFileException missing) {
            // A world without a compacted prefix has no index.
        } catch (IOException | RuntimeException invalid) {
            LOG.warn("Agent chat recovery skipped invalid archive index");
        }
        try {
            var saved = decode(files.checkpoint(), ChatCheckpoint.class);
            if (valid(saved) && Objects.equals(saved.getLatestArchive(), lastId())
                    && (archived == null || saved.getThrough() >= archived.getThrough())) return saved;
        } catch (NoSuchFileException missing) {
            // First open of a new or legacy save.
        } catch (IOException | RuntimeException invalid) {
            LOG.warn("Agent chat recovery skipped invalid checkpoint");
        }
        return archived;
    }

    /** Optional hints must name a contiguous suffix of the committed archive. */
    private void restoreSegments(List<Segment> hints) {
        if (hints == null || hints.size() > INDEXED_SEGMENTS || hints.size() > entries.size()) return;
        for (int i = 0; i < hints.size(); i++) {
            var hint = hints.get(i);
            var entry = entries.get(entries.size() - hints.size() + i);
            if (hint == null || !entry.getId().equals(hint.getId())) return;
        }
        segments = List.copyOf(hints);
    }

    private boolean valid(ChatCheckpoint saved) throws IOException {
        long position = saved.getThrough();
        return position > 0 && position <= transcript.size()
                && saved.getBoundary().equals(digest(transcript.boundary(position)))
                && saved.getTurns().size() <= ChatLimits.MAX_STORED_TURNS
                && (saved.getCompactedTurns() == null
                    || (saved.getCompactedTurns() >= 0 && saved.getCompactedTurns() <= saved.getTurns().size()))
                && saved.getTurns().stream().allMatch(ChatJournal::validTurn);
    }

    private static boolean validTurn(PublicChatTurn turn) {
        if (turn == null || turn.getPlayer() == null || turn.getPlayer().getText() == null
                || turn.getAssistant() == null || turn.getAssistant().getText() == null) return false;
        boolean hasActions = turn.getActions() != null && !turn.getActions().isEmpty();
        if (turn.isActionsOnly()) return hasActions && !turn.isSilent() && turn.getAssistant().getText().isEmpty();
        return turn.isSilent() ? !hasActions && turn.getAssistant().getText().isEmpty()
                : !turn.getAssistant().getText().isBlank();
    }

    public boolean checkpoint(ChatCheckpoint saved) {
        try {
            files.saveCheckpoint(encode(saved));
            return true;
        } catch (IOException | RuntimeException failure) {
            // Original messages are durable independently of this acceleration structure.
            LOG.warn("Agent chat checkpoint unavailable, will recover from transcript");
            return false;
        }
    }

    public static int turnBytes(PublicChatTurn turn) {
        return GSON.toJson(turn).getBytes(UTF_8).length + 1;
    }

    public void archive(List<PublicChatTurn> turns, ChatCheckpoint remaining) throws IOException {
        archive(turns, remaining, null);
    }

    public void archive(List<PublicChatTurn> turns, ChatCheckpoint remaining, SegmentSummary summary) throws IOException {
        String page = GSON.toJson(turns);
        String id = "h_" + digest(page.getBytes(UTF_8));
        var row = new ChatArchiveIndex.Entry(id, turns.size(), turns.get(0).getPlayer().getRecordedAt(),
                turns.get(turns.size() - 1).getAssistant().getRecordedAt());
        var next = new ArrayList<>(entries);
        next.add(row);
        files.saveArchive(id, page);
        var hints = new ArrayList<>(segments);
        String hash = null;
        if (SegmentSummaries.valid(summary, turns)) {
            try {
                hash = saveSummary(id, summary);
            } catch (IOException | RuntimeException unavailable) {
                LOG.warn("Agent chat segment unavailable, scheduling repair");
            }
        }
        hints.add(SegmentIndex.build(id, hash, turns, hash == null ? null : summary));
        var saved = new ChatCheckpoint(remaining.getThrough(), remaining.getBoundary(), id, remaining.getSummary(),
                remaining.getTurns(), remaining.getEchoKeys());
        saved.setSummaryArchive(summary == null ? remaining.getSummaryArchive() : id);
        saved.setCompactedTurns(remaining.getCompactedTurns());
        saved.setLocalCompactedAt(remaining.getLocalCompactedAt());
        saved.setModelWindow(remaining.getModelWindow());
        saved.setProtectionSessionGeneration(remaining.getProtectionSessionGeneration());
        saved.setProtectionLeases(remaining.getProtectionLeases());
        publish(next, saved, hints);
        if (hash != null) projection.quotes(id, saved.getProtectionSessionGeneration(), turns, summary);
    }

    /** The same atomic index rename publishes both the archive cursor and the summary digest. */
    private void publish(List<ChatArchiveIndex.Entry> pages, ChatCheckpoint saved, List<Segment> hints)
            throws IOException {
        var bounded = hints.subList(Math.max(0, hints.size() - INDEXED_SEGMENTS), hints.size());
        String json = encode(new ChatArchiveIndex(pages, saved, bounded));
        // Original pages and the recovery point take precedence over optional lookup metadata.
        while (!bounded.isEmpty() && json.getBytes(UTF_8).length > ChatFiles.MAX_BYTES) {
            bounded = bounded.subList((bounded.size() + 1) / 2, bounded.size());
            json = encode(new ChatArchiveIndex(pages, saved, bounded.isEmpty() ? null : bounded));
        }
        files.saveIndex(json);
        entries = pages;
        archived = saved;
        segments = List.copyOf(bounded);
    }

    public String pendingSummary() {
        return pendingSummary(Set.of());
    }

    public String pendingSummary(Set<String> skipped) {
        for (int i = segments.size() - 1; i >= 0; i--) {
            var row = segments.get(i);
            if (row.getDigest() == null && !skipped.contains(row.getId())) return row.getId();
        }
        return null;
    }

    public void retainPending(Set<String> skipped) {
        if (skipped.isEmpty()) return;
        var pending = new HashSet<String>();
        for (var row : segments) if (row.getDigest() == null) pending.add(row.getId());
        skipped.retainAll(pending);
    }

    public boolean completeSummary(String id, SegmentSummary summary) throws IOException {
        for (int i = segments.size() - 1; i >= 0; i--) {
            var row = segments.get(i);
            if (!row.getId().equals(id) || row.getDigest() != null) continue;
            var turns = read(id);
            if (!SegmentSummaries.valid(summary, turns)) return false;
            var next = new ArrayList<>(segments);
            next.set(i, SegmentIndex.build(id, saveSummary(id, summary), turns, summary));
            publish(entries, archived, next);
            projection.quotes(id, archived.getProtectionSessionGeneration(), turns, summary);
            return segments.stream().anyMatch(segment -> segment.getId().equals(id));
        }
        return false;
    }

    private String saveSummary(String id, SegmentSummary summary) throws IOException {
        String json = GSON.toJson(summary);
        files.saveSegment(id, json);
        return digest(json.getBytes(UTF_8));
    }

    public SegmentSummary summary(String id, List<PublicChatTurn> turns) {
        for (var row : segments) {
            if (row.getId().equals(id)) return readSummary(row, turns);
        }
        return null;
    }

    private SegmentSummary readSummary(Segment row, List<PublicChatTurn> turns) {
        if (row.getDigest() == null) return null;
        try {
            String json = files.segment(row.getId());
            if (!row.getDigest().equals(digest(json.getBytes(UTF_8)))) return null;
            var value = GSON.fromJson(json, SegmentSummary.class);
            return SegmentSummaries.valid(value, turns) ? value : null;
        } catch (IOException | RuntimeException invalid) {
            return null;
        }
    }

    public List<RecallHit> recall(PublicChatLine input) throws IOException {
        transcript.size();
        var recall = new SegmentRecall(input);
        int first = entries.size() - segments.size();
        for (int offset : recall.candidates(entries.size(), segments)) {
            String id = entries.get(offset).getId();
            try {
                var page = readPage(id);
                var hint = offset >= first ? segments.get(offset - first) : null;
                var summary = hint == null ? null : readSummary(hint, page);
                // Only legacy and pending pages can fall back to raw excerpts.
                if (summary == null && hint != null && hint.getDigest() != null) continue;
                recall.accept(offset, id, page, summary);
            } catch (IOException | RuntimeException invalid) {
                LOG.warn("Agent chat recall skipped damaged page");
            }
        }
        return recall.result();
    }

    public String lastId() {
        return entries.isEmpty() ? null : entries.get(entries.size() - 1).getId();
    }

    public String summaryArchive() {
        return archived == null ? null : archived.getSummaryArchive();
    }

    public List<ChatArchiveIndex.Entry> list(int offset, int limit) throws IOException {
        transcript.size(); // Closed workspaces also invalidate cached index access.
        if (offset < 0 || limit < 1 || limit > ChatLimits.MAX_INDEX_PAGE) {
            throw AgentException.invalidArgument("Invalid archive page");
        }
        int first = Math.max(0, entries.size() - offset);
        var page = new ArrayList<ChatArchiveIndex.Entry>();
        for (int i = first - 1; i >= 0 && page.size() < limit; i--) page.add(entries.get(i));
        return List.copyOf(page);
    }

    public List<PublicChatTurn> read(String id) throws IOException {
        if (entries.stream().noneMatch(row -> row.getId().equals(id))) {
            throw AgentException.invalidArgument("Unknown archive ID");
        }
        return readPage(id);
    }

    /** Legacy backfill: locate the player line for a chat transcript event id across committed archives. */
    public PublicChatLine findPlayerByChatEventId(String eventId) throws IOException {
        if (eventId == null || eventId.isBlank()) return null;
        for (String archiveId : archiveIdsNewestFirst()) {
            var player = RecallChatSpeaker.playerFromTurns(readPage(archiveId), eventId);
            if (player != null) return player;
        }
        return null;
    }

    List<String> archiveIdsNewestFirst() {
        var ids = new ArrayList<String>(entries.size());
        for (int i = entries.size() - 1; i >= 0; i--) ids.add(entries.get(i).getId());
        return ids;
    }

    private List<PublicChatTurn> readPage(String id) throws IOException {
        String page = files.archive(id);
        if (!id.equals("h_" + digest(page.getBytes(UTF_8)))) throw new IOException("Invalid archive digest");
        var turns = List.of(GSON.fromJson(page, PublicChatTurn[].class));
        if (!turns.stream().allMatch(ChatJournal::validTurn)) throw new IOException("Invalid archived turn");
        return turns;
    }

    private static String encode(Object value) {
        var json = new JsonObject();
        json.addProperty("version", VERSION);
        var payload = GSON.toJsonTree(value);
        json.add("payload", payload);
        json.addProperty("sha256", digest(payload.toString().getBytes(UTF_8)));
        return json.toString();
    }

    private static <T> T decode(String text, Class<T> type) throws IOException {
        var json = JsonParser.parseString(text).getAsJsonObject();
        var payload = json.get("payload");
        if (json.get("version").getAsInt() != VERSION
                || !digest(payload.toString().getBytes(UTF_8)).equals(json.get("sha256").getAsString())) {
            throw new IOException("Invalid chat file");
        }
        return GSON.fromJson(payload, type);
    }

    public static String digest(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException error) {
            throw AgentException.invalidArgument("SHA-256 unavailable", error);
        }
    }
}
