package mcbot.log.bootstrap;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.RollingFileAppender;
import org.apache.logging.log4j.core.appender.rolling.DefaultRolloverStrategy;
import org.apache.logging.log4j.core.appender.rolling.SizeBasedTriggeringPolicy;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.layout.PatternLayout;

import mcbot.log.constant.McbotLogProperties;

/**
 * Adds a dedicated rolling file for loggers under {@link McbotLogProperties#LOGGER_NAME} without
 * replacing Forge / Minecraft console and {@code latest.log} wiring.
 */
public final class McbotLogging {

    private static final AtomicBoolean INSTALLED = new AtomicBoolean();

    private McbotLogging() {}

    /**
     * Resolves the log directory: {@link McbotLogProperties#DIRECTORY_PROPERTY} when set, otherwise
     * {@code gameDirectory.resolve(DEFAULT_RELATIVE_DIR)}.
     */
    public static Path resolveLogDirectory(Path gameDirectory) {
        String override = System.getProperty(McbotLogProperties.DIRECTORY_PROPERTY);
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        return gameDirectory.resolve(McbotLogProperties.DEFAULT_RELATIVE_DIR);
    }

    /** Idempotent; failures are reported to {@code System.err} and do not propagate. */
    public static void install(Path logDirectory) {
        if (!INSTALLED.compareAndSet(false, true)) {
            return;
        }
        try {
            installRollingFile(logDirectory);
        } catch (RuntimeException e) {
            INSTALLED.set(false);
            reportFailure(e);
        }
    }

    private static void installRollingFile(Path logDirectory) {
        try {
            Files.createDirectories(logDirectory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Path activeLog = logDirectory.resolve(McbotLogProperties.LOG_FILE_NAME);
        Path rolledPattern = logDirectory.resolve("mcbot-%i.log");

        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        Configuration config = context.getConfiguration();
        if (config.getAppender(McbotLogProperties.ROLLING_APPENDER_NAME) != null) {
            return;
        }

        PatternLayout layout =
                PatternLayout.newBuilder()
                        .withPattern(McbotLogProperties.FILE_LOG_PATTERN)
                        .withConfiguration(config)
                        .build();

        RollingFileAppender appender =
                RollingFileAppender.newBuilder()
                        .setName(McbotLogProperties.ROLLING_APPENDER_NAME)
                        .withFileName(activeLog.toString())
                        .withFilePattern(rolledPattern.toString())
                        .withPolicy(SizeBasedTriggeringPolicy.createPolicy("10 MB"))
                        .withStrategy(
                                DefaultRolloverStrategy.newBuilder()
                                        .withConfig(config)
                                        .withMax("5")
                                        .build())
                        .setLayout(layout)
                        .setConfiguration(config)
                        .build();
        appender.start();
        config.addAppender(appender);

        LoggerConfig loggerConfig = config.getLoggerConfig(McbotLogProperties.LOGGER_NAME);
        if (!McbotLogProperties.LOGGER_NAME.equals(loggerConfig.getName())) {
            loggerConfig = new LoggerConfig(McbotLogProperties.LOGGER_NAME, null, true);
            config.addLogger(McbotLogProperties.LOGGER_NAME, loggerConfig);
        } else {
            loggerConfig.setAdditive(true);
        }
        loggerConfig.addAppender(appender, null, null);
        context.updateLoggers();
    }

    private static void reportFailure(Throwable e) {
        System.err.println("[mcbot] McbotLogging.install failed: " + e.getMessage());
        e.printStackTrace(System.err);
    }
}