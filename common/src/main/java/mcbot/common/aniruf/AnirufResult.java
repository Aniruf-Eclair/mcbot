package mcbot.common.aniruf;

import mcbot.common.basic.BasicResult;

/**
 * MC-facing bound output base in {@code <A>/<B>/domain/*Result}.
 * Gameplay {@code *Result} classes extend {@link AnirufResult} to inherit {@link AnirufParam#getTimestamp()}.
 */
public abstract class AnirufResult extends AnirufParam implements BasicResult {}