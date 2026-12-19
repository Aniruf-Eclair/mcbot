package mcbot.log.constant;

import mcbot.platform.storage.constant.StorageLayout;

/** System properties and defaults for mcbot file logging. */
public final class McbotLogProperties {

    /** JVM override: absolute or relative path to the log directory (not the file). */
    public static final String DIRECTORY_PROPERTY = "mcbot.log.directory";

    /** Subdirectory under the game directory when {@link #DIRECTORY_PROPERTY} is unset. */
    public static final String DEFAULT_RELATIVE_DIR = StorageLayout.LOG_DIRECTORY_RELATIVE;

    public static final String LOG_FILE_NAME = StorageLayout.LOG_FILE_NAME;

    public static final String LOGGER_NAME = "mcbot";

    public static final String ROLLING_APPENDER_NAME = "McbotRollingFile";

    public static final String FILE_LOG_PATTERN =
            "%d{yyyy-MM-dd HH:mm:ss.SSS} [%t] %-5level %logger{36} - %msg%n";

    private McbotLogProperties() {}
}