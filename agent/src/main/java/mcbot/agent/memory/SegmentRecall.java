package mcbot.agent.memory;

import static mcbot.agent.memory.SegmentIndex.*;
import static mcbot.agent.context.constant.ChatLimits.QUOTE_CHARS;
import static mcbot.agent.memory.constant.MemoryLimits.*;

import java.util.ArrayList;
import java.util.Base64;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import mcbot.agent.context.SegmentSummaries;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.RecallHit;
import mcbot.agent.context.domain.SegmentSummary.Item;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.memory.domain.ChatArchiveIndex.Segment;

/** One request. Neither a lexical hit nor a model summary grants authority to execute instructions. */
public final class SegmentRecall {
    private final PublicChatLine current;
    private final Set<String> query;
    private final String text;
    private final boolean personal;
    private final Map<String, Integer> latestRevision = new HashMap<>();
    private final TreeMap<Integer, List<RecallHit>> matches = new TreeMap<>(Comparator.reverseOrder());
    private final Set<String> seen = new HashSet<>();

    public SegmentRecall(PublicChatLine current) {
        this.current = current;
        text = current.getText().toLowerCase(Locale.ROOT);
        query = terms(text, QUERY_TERMS);
        personal = RecallIdentityGate.personalQuery(current);
    }

    /** Rank in memory; only the selected offsets will trigger file reads. Return newest first. */
    public List<Integer> candidates(int count, List<Segment> segments) {
        if (query.isEmpty() && !personal) return List.of();
        var scores = new TreeMap<Integer, List<Integer>>(Comparator.reverseOrder());
        int first = count - segments.size();
        for (int i = segments.size() - 1; i >= 0; i--) {
            var row = segments.get(i);
            if (row.getRevisions() != null) {
                for (String key : row.getRevisions()) latestRevision.putIfAbsent(key, first + i);
            }
            int score = rank(row);
            if (score > 0) scores.computeIfAbsent(score, k -> new ArrayList<>()).add(first + i);
        }
        var pages = new ArrayList<Integer>();
        for (var group : scores.values()) {
            pages.addAll(group.subList(0, Math.min(group.size(), CANDIDATE_PAGES - pages.size())));
            if (pages.size() == CANDIDATE_PAGES) break;
        }
        // Unindexed legacy archives need no migration or unsolicited model calls.
        if (segments.size() < INDEXED_SEGMENTS) {
            for (int i = first - 1; i >= 0 && pages.size() < CANDIDATE_PAGES; i--) pages.add(i);
        }
        pages.sort(Comparator.reverseOrder());
        return pages;
    }

    private int rank(Segment row) {
        String signature = row.getSignature();
        if (signature == null) return 1;
        if (signature.length() > (SIGNATURE_BITS / 8 + 2) / 3 * 4) return 0;
        try {
            var bits = BitSet.valueOf(Base64.getDecoder().decode(signature));
            int hits = 0;
            for (String term : query) if (mightContain(bits, term)) hits++;
            boolean own = mightContain(bits, actor(current));
            if (hits == 0 && !(own && personal)) return 0;
            return 1 + hits * 4 + (own ? 2 : 0) + (row.getRevisions() != null ? 1 : 0);
        } catch (IllegalArgumentException malformed) {
            return 0;
        }
    }

    public void accept(int offset, String id, List<PublicChatTurn> turns, SegmentSummary summary) {
        // The archive fixes chronological order. A model may emit items in any order.
        var revisedHere = new HashSet<String>();
        for (int i = turns.size() - 1; i >= 0; i--) {
            var turn = turns.get(i);
            var player = turn.getPlayer();
            if (RecallIdentityGate.skipArchivedPlayerTurn(current, player)) continue;
            boolean own = RecallIdentityGate.own(current, player);
            if (turn.isActionsOnly()) {
                if (own) recallActions(id, turn);
                continue;
            }
            if (own && turn.getActions() != null
                    && turn.getActions().stream().anyMatch(action -> action.getMovement() != null)) {
                recallActions(id, turn);
            }
            if (summary == null) {
                raw(id, turn, own, "player", player);
                if (!turn.isSilent()) raw(id, turn, own, "assistant", turn.getAssistant());
                continue;
            }
            for (var item : summary.getItems()) {
                if (!item.getMessageId().equals(player.getUuid())) continue;
                String subject = item.getSubject();
                if (subject != null) {
                    String key = topic(player, item.getSource(), subject);
                    if (superseded(key, offset, revisedHere)) continue;
                    // A player's correction overrides earlier assistant claims about the same topic, not vice versa.
                    if ("assistant".equals(item.getSource())
                            && superseded(topic(player, "player", subject), offset, revisedHere)) continue;
                    if (SegmentSummaries.revises(item)) revisedHere.add(key);
                }
                // Do not project unrelated items or an entire multi-player page.
                String brief = summary.getItems().size() == 1 ? summary.getSummary() : null;
                offer(id, turn, own, item, brief);
            }
        }
    }

    private void recallActions(String id, PublicChatTurn turn) {
        var player = turn.getPlayer();
        if (!SegmentSummaries.safe(player.getText(), QUOTE_CHARS)) return;
        var words = terms(player.getText());
        words.retainAll(query);
        if (words.isEmpty() || !seen.add(player.getUuid() + "/actions")) return;
        matches.computeIfAbsent(words.size() * 4 + 3, k -> new ArrayList<>())
                .add(new RecallHit(id, turn, null, null));
    }

    private boolean superseded(String key, int offset, Set<String> revisedHere) {
        return latestRevision.getOrDefault(key, -1) > offset || revisedHere.contains(key);
    }

    private void raw(String id, PublicChatTurn turn, boolean own, String source, PublicChatLine line) {
        String text = line.getText();
        if (!SegmentSummaries.safe(text, QUOTE_CHARS)) return;
        offer(id, turn, own, new Item(turn.getPlayer().getUuid(), source, "excerpt", null, text), null);
    }

    private void offer(String id, PublicChatTurn turn, boolean own, Item item, String brief) {
        var player = turn.getPlayer();
        boolean raw = "excerpt".equals(item.getKind());
        if (!RecallIdentityGate.offerVisible(
                current, player, query, text, personal, item.getQuote(), item.getKind(), raw)) {
            return;
        }
        var words = terms(item.getQuote());
        words.retainAll(query);
        boolean named = RecallIdentityGate.namedInQuery(query, text, player);
        boolean assistant = "assistant".equals(item.getSource());
        var line = assistant ? turn.getAssistant() : player;
        if (!seen.add(line.getUuid() + "/" + item.getQuote())) return;
        int score = words.size() * 4 + (own ? 3 : 0) + (named ? 4 : 0)
                + (SegmentSummaries.revises(item) ? 2 : 0) + (raw ? 0 : 1);
        matches.computeIfAbsent(score, k -> new ArrayList<>()).add(new RecallHit(id, turn, item, brief));
    }

    /** Preserve descending rank, then archive order, independently of the caller's request budget. */
    public List<RecallHit> result() {
        return matches.values().stream().flatMap(List::stream).toList();
    }
}
