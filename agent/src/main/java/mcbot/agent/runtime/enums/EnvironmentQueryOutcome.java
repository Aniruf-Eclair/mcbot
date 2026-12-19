package mcbot.agent.runtime.enums;

/**
 * Terminal outcome of one environment-triggered query submission.
 *
 * <ul>
 *   <li>{@link #BUSY} the serial query lane already has an active or queued query; nothing was changed.</li>
 *   <li>{@link #REJECTED} the channel is closed/inactive or the trigger was invalid.</li>
 *   <li>{@link #EXPIRED} the trigger was already past its expiration tick when submitted.</li>
 *   <li>{@link #REPLIED} the turn published speech on the reply channel.</li>
 *   <li>{@link #ABORTED} the lifecycle generation changed or the channel closed before settlement.</li>
 *   <li>{@link #FAILED} model, workspace or protocol failure prevented a settled replied turn.</li>
 * </ul>
 */
public enum EnvironmentQueryOutcome {
    BUSY,
    REJECTED,
    EXPIRED,
    REPLIED,
    ABORTED,
    FAILED
}
