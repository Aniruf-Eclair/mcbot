package mcbot.attention.algorithm.spatial.domain;

import java.util.List;
import lombok.Data;
import mcbot.common.basic.BasicResult;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.common.spatial.Vec3d;

/** Fixed-horizon motion forecast qualification; not a calibrated probability. */
@Data
public final class ForecastAvailability implements BasicResult {
    public static final String STATUS_AVAILABLE = "available";
    public static final String STATUS_UNAVAILABLE = "unavailable";
    public static final String STATUS_DEGRADED = "degraded";

    public static final String BASIS_CONTINUOUS_HISTORY = "continuous_history";
    public static final String BASIS_HIGH_AGREEMENT = "high_agreement";
    public static final String BASIS_PARTIAL_VISIBILITY = "partial_visibility";

    public static final String VERIFIED = "verified";
    public static final String UNVERIFIED = "unverified";

    @InfoParam(ParamTag.STATUS)
    private final String status;
    @InfoParam(ParamTag.REASON)
    private final String reason;
    @InfoParam(ParamTag.DURATION)
    private final Integer horizonTicks;
    @InfoParam(ParamTag.COLLECTION)
    private final List<Long> sourceClientTicks;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sourceWorldTickFrom;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long sourceWorldTickTo;
    @InfoParam(ParamTag.SAMPLE_TICK)
    private final Long expiryWorldTick;
    @InfoParam(ParamTag.CONFIDENCE)
    private final String confidenceBasis;
    @InfoParam(ParamTag.STATUS)
    private final String verification;
    @InfoParam(ParamTag.EXPECTED)
    private final Vec3d displacementWorld;
    @InfoParam(ParamTag.RESULT)
    private final MotionTrend trend;

    public static ForecastAvailability unavailable(String reason) {
        return new ForecastAvailability(STATUS_UNAVAILABLE, reason, null, null, null, null, null, null, null, null, null);
    }

    public boolean hasDisplacement() {
        return displacementWorld != null;
    }
}