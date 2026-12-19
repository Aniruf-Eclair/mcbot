package mcbot.aniruf.exception;

import mcbot.common.exception.McbotException;

/** A native read could not fit this tick. The query scheduler retries the sampler next tick. */
public final class QueryBudgetException extends McbotException {
    public QueryBudgetException() {
        super("aniruf.query_budget", "Insufficient sampling budget for this tick");
    }

    @Override
    public Throwable fillInStackTrace() { return this; }
}
