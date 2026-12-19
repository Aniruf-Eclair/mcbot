package mcbot.aniruf.motion.look;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Properties;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Precomputed angle progression for each duration supported by the bundled turn profile. */
final class TurnProfile {
    private static final TurnProfile BUNDLED = load();
    @InfoParam({ParamTag.ORIENTATION, ParamTag.RANGE})
    private final double[] angleLimits;
    @InfoParam(ParamTag.EVIDENCE)
    private final double[][] samplesByAngle;

    private TurnProfile(@InfoParam(ParamTag.PROGRESS) double[] progress,
            @InfoParam({ParamTag.ORIENTATION, ParamTag.RANGE}) double[] angleLimits, int[] durations) {
        if (progress.length < 2 || progress[0] != 0 || progress[progress.length - 1] != 1
                || angleLimits.length != durations.length || angleLimits.length == 0)
            throw new IllegalArgumentException("Invalid turn profile dimensions");
        for (int i = 1; i < progress.length; i++) {
            if (!Double.isFinite(progress[i]) || progress[i] < progress[i - 1])
                throw new IllegalArgumentException("Turn profile progress must increase from 0 to 1");
        }
        this.angleLimits = angleLimits;
        samplesByAngle = new double[angleLimits.length][];
        double precedingLimit = 0;
        for (int i = 0; i < angleLimits.length; i++) {
            if (!Double.isFinite(angleLimits[i]) || angleLimits[i] <= precedingLimit || durations[i] < 1 || durations[i] > 60)
                throw new IllegalArgumentException("Invalid turn profile angle or duration");
            precedingLimit = angleLimits[i];
            samplesByAngle[i] = resample(progress, durations[i]);
        }
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.OBSERVATION})
    static double[] samples(@InfoParam(ParamTag.ORIENTATION) double angle) {
        int i = 0;
        while (i < BUNDLED.angleLimits.length - 1 && angle > BUNDLED.angleLimits[i]) i++;
        return BUNDLED.samplesByAngle[i];
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    private static double[] resample(@InfoParam(ParamTag.PROGRESS) double[] progress,
            @InfoParam(ParamTag.DURATION) int duration) {
        var samples = new double[duration + 1];
        for (int tick = 1; tick < duration; tick++) {
            double position = (double) tick * (progress.length - 1) / duration;
            int lower = (int) position;
            samples[tick] = progress[lower] + (progress[lower + 1] - progress[lower]) * (position - lower);
        }
        samples[duration] = 1;
        return samples;
    }

    @InfoMethod({MethodTag.POSTURE, MethodTag.MOVEMENT, MethodTag.STATE})
    private static TurnProfile load() {
        var properties = new Properties();
        try (InputStream input = TurnProfile.class.getResourceAsStream("turn-profile.properties")) {
            if (input == null) throw new IOException("Missing turn-profile.properties");
            properties.load(input);
            return new TurnProfile(
                    Arrays.stream(properties.getProperty("progress").split(",")).mapToDouble(Double::parseDouble).toArray(),
                    Arrays.stream(properties.getProperty("angle_limits").split(",")).mapToDouble(Double::parseDouble).toArray(),
                    Arrays.stream(properties.getProperty("duration_ticks").split(",")).mapToInt(Integer::parseInt).toArray());
        } catch (IOException | RuntimeException error) {
            throw new IllegalStateException("Cannot load the bundled turn profile", error);
        }
    }
}