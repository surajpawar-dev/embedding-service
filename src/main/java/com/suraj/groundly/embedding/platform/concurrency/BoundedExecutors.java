package com.suraj.groundly.embedding.platform.concurrency;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Builds named, bounded pools that finish their work on shutdown. */
public final class BoundedExecutors {

    private BoundedExecutors() {}

    public static ThreadPoolTaskExecutor create(String namePrefix, PoolSettings settings) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix(namePrefix);
        executor.setCorePoolSize(settings.coreSize());
        executor.setMaxPoolSize(settings.maxSize());
        executor.setQueueCapacity(settings.queueCapacity());
        executor.setKeepAliveSeconds((int) settings.keepAlive().toSeconds());
        executor.setAllowCoreThreadTimeOut(true);
        executor.setTaskDecorator(new ContextPropagatingTaskDecorator());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationMillis(settings.awaitTermination().toMillis());
        executor.initialize();
        return executor;
    }
}
