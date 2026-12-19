package mcbot.agent.memory;

import static java.nio.charset.StandardCharsets.UTF_8;
import static mcbot.agent.context.constant.ChatLimits.QUOTE_CHARS;
import static mcbot.agent.memory.constant.MemoryLimits.*;

import java.util.ArrayList;
import java.util.Base64;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import mcbot.agent.context.SegmentSummaries;
import mcbot.agent.context.domain.PublicChatLine;
import mcbot.agent.context.domain.PublicChatTurn;
import mcbot.agent.context.domain.SegmentSummary;
import mcbot.agent.memory.domain.ChatArchiveIndex.Segment;

/** A hit in this lossy filter only authorizes a page read. Quotes always come from checked originals. */
public final class SegmentIndex {
    private static final Pattern TERM = Pattern.compile("[\\p{IsHan}]{2,}|[a-z_][a-z_0-9]*|-?\\d+");
    private static final Set<String> COMMON = Set.of("记得", "还记", "以前", "之前", "上次", "刚才", "那个", "这个",
            "说过", "说的", "我说", "说了", "过的", "什么", "在哪", "哪里", "怎么", "知道", "告诉", "我的", "你的");

    private SegmentIndex() {}

    public static Segment build(String id, String digest, List<PublicChatTurn> turns, SegmentSummary summary) {
        var bits = new BitSet(SIGNATURE_BITS);
        var revisions = new ArrayList<String>();
        if (summary == null) {
            for (var turn : turns) {
                add(bits, turn.getPlayer(), turn.getPlayer().getText());
                if (!turn.isSilent() && !turn.isActionsOnly()) add(bits, turn.getPlayer(), turn.getAssistant().getText());
            }
        } else {
            var players = new HashMap<String, PublicChatLine>();
            for (var turn : turns) {
                var player = turn.getPlayer();
                players.put(player.getUuid(), player);
                // No summary quote is permitted for this row. Match locally without exposing the request.
                if (turn.isActionsOnly()) add(bits, player, player.getText());
            }
            for (var item : summary.getItems()) {
                var player = players.get(item.getMessageId());
                add(bits, player, item.getQuote());
                if (SegmentSummaries.revises(item)) {
                    revisions.add(topic(player, item.getSource(), item.getSubject()));
                }
            }
        }
        return new Segment(id, digest, Base64.getEncoder().encodeToString(bits.toByteArray()),
                revisions.isEmpty() ? null : List.copyOf(revisions));
    }

    static Set<String> terms(String text) {
        return terms(text, QUOTE_CHARS);
    }

    static Set<String> terms(String text, int limit) {
        var terms = new LinkedHashSet<String>();
        var matcher = TERM.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find() && terms.size() < limit) {
            String word = matcher.group();
            if (Character.UnicodeScript.of(word.codePointAt(0)) != Character.UnicodeScript.HAN) {
                terms.add(word);
                continue;
            }
            for (int i = 0; i < word.length() - 1 && terms.size() < limit; i++) {
                String pair = word.substring(i, i + 2);
                if (!COMMON.contains(pair)) terms.add(pair);
            }
        }
        return terms;
    }

    static String name(PublicChatLine player) {
        return player.getSender() == null ? "" : player.getSender().toLowerCase(Locale.ROOT);
    }

    static String actor(PublicChatLine player) {
        return player.getPlayerUuid() == null ? "@" + name(player) : "#" + player.getPlayerUuid();
    }

    /** Compact, opaque tombstone for an older claim, even when the old query uses obsolete coordinates. */
    static String topic(PublicChatLine player, String source, String subject) {
        String key = actor(player) + ":" + source + ":" + subject.strip().toLowerCase(Locale.ROOT);
        return UUID.nameUUIDFromBytes(key.getBytes(UTF_8)).toString();
    }

    private static void add(BitSet bits, PublicChatLine player, String quote) {
        if (!SegmentSummaries.safe(quote, QUOTE_CHARS)) return;
        mark(bits, actor(player));
        for (var term : terms(name(player))) mark(bits, term);
        for (var term : terms(quote)) mark(bits, term);
    }

    private static void mark(BitSet bits, String word) {
        int hash = word.hashCode() * 0x9e3779b9;
        bits.set(Math.floorMod(hash, SIGNATURE_BITS));
        bits.set((hash >>> 16) % SIGNATURE_BITS);
    }

    static boolean mightContain(BitSet bits, String word) {
        int hash = word.hashCode() * 0x9e3779b9;
        return bits.get(Math.floorMod(hash, SIGNATURE_BITS)) && bits.get((hash >>> 16) % SIGNATURE_BITS);
    }
}
