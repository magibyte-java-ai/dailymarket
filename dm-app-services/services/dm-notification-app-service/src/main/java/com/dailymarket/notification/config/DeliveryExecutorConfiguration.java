package com.dailymarket.notification.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** The pool that calls the channel providers after commit (bounded; when full the caller thread sends). */
@Configuration
public class DeliveryExecutorConfiguration {

    @Bean(name = "notificationDeliveryExecutor")
    public ThreadPoolTaskExecutor notificationDeliveryExecutor(NotificationProperties props) {
        ThreadPoolTaskExecutor ex = new ThreadPoolTaskExecutor();
        int threads = Math.max(1, props.getDelivery().getWorkerThreads());
        ex.setCorePoolSize(threads);
        ex.setMaxPoolSize(threads);
        ex.setQueueCapacity(1000);
        ex.setThreadNamePrefix("notify-");
        ex.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
        ex.setWaitForTasksToCompleteOnShutdown(true);
        ex.setAwaitTerminationSeconds(20);
        ex.initialize();
        return ex;
    }
}
