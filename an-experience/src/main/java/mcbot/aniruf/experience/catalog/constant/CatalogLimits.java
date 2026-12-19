package mcbot.aniruf.experience.catalog.constant;

import java.util.regex.Pattern;

public final class CatalogLimits {

    private CatalogLimits() {}

    public static final String RESOURCE_ROOT = "mcbot/experience/";
    public static final String TOPICS_RESOURCE = RESOURCE_ROOT + "topics.txt";
    public static final String NOTES_PREFIX = RESOURCE_ROOT + "notes/";

    public static final int MIN_TOPIC_COUNT = 1;
    public static final int MAX_TOPIC_COUNT = 64;
    public static final int MAX_MANIFEST_BYTES = 4096;
    public static final int MAX_NOTE_BYTES = 4096;

    public static final Pattern TOPIC_ID = Pattern.compile("[a-z][a-z0-9_]{0,47}");
}