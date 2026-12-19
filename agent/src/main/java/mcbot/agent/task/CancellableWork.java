package mcbot.agent.task;

/** A session can retire pending work while keeping its queues available for a new generation. */
public interface CancellableWork extends AutoCloseable {
    void cancelAll();

    @Override
    void close();
}
