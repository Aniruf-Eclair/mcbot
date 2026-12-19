package mcbot.agent.memory;

import static mcbot.agent.memory.SegmentIndex.name;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import mcbot.agent.context.domain.PublicChatLine;

/** Shared speaker identity and visibility rules for chat archive recall and chat-sourced impressions. */
public final class RecallIdentityGate {
    private static final Pattern PERSONAL = Pattern.compile(
            "(?:你?还?记得我吗?|我(?:以前|上次|之前)?说过什么|我的约定)[？?。!！]*");

    private RecallIdentityGate() {}

    public static boolean personalQuery(PublicChatLine current) {
        return PERSONAL.matcher(current.getText().strip()).matches();
    }

    public static boolean own(PublicChatLine current, PublicChatLine archivedPlayer) {
        boolean sameName = !name(archivedPlayer).isEmpty() && name(archivedPlayer).equals(name(current));
        boolean identified = archivedPlayer.getPlayerUuid() != null && current.getPlayerUuid() != null;
        return identified ? archivedPlayer.getPlayerUuid().equals(current.getPlayerUuid()) : sameName;
    }

    /** Skip an archived player turn when the display name matches but UUIDs do not (impersonation). */
    public static boolean skipArchivedPlayerTurn(PublicChatLine current, PublicChatLine archivedPlayer) {
        boolean sameName = !name(archivedPlayer).isEmpty() && name(archivedPlayer).equals(name(current));
        return sameName && !own(current, archivedPlayer);
    }

    public static boolean namedInQuery(
            Set<String> query, String currentTextLower, PublicChatLine archivedPlayer) {
        String speakerName = name(archivedPlayer);
        if (speakerName.isEmpty()) return false;
        return query.contains(speakerName)
                || (Character.UnicodeScript.of(speakerName.codePointAt(0)) == Character.UnicodeScript.HAN
                        && currentTextLower.contains(speakerName));
    }

    /**
     * Mirrors {@link SegmentRecall} item {@code offer()} visibility: lexical overlap, named speaker,
     * personal self-recall, and public {@code location} kinds.
     */
    public static boolean offerVisible(
            PublicChatLine current,
            PublicChatLine archivedPlayer,
            Set<String> query,
            String currentTextLower,
            boolean personal,
            String itemQuote,
            String itemKind,
            boolean rawExcerpt) {
        var words = SegmentIndex.terms(itemQuote);
        words.retainAll(query);
        boolean named = namedInQuery(query, currentTextLower, archivedPlayer);
        boolean own = own(current, archivedPlayer);
        if (words.isEmpty() && !named && !(own && personal && !rawExcerpt)) return false;
        if (!own && !named && (personal || rawExcerpt || !"location".equals(itemKind))) return false;
        return true;
    }

    static String lowerText(PublicChatLine current) {
        return current.getText().toLowerCase(Locale.ROOT);
    }
}