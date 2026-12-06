package ma.kulha.offer.infrastructure.persistence;

import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableScheduling
class OfferSchedulingConfig {
    @Bean
    ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(4);
        scheduler.setThreadNamePrefix("kulha-scheduler-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(30);
        scheduler.setRemoveOnCancelPolicy(true);
        return scheduler;
    }

    @Bean
    MeterBinder kulhaSchedulerMetrics(ObjectProvider<ThreadPoolTaskScheduler> schedulerProvider) {
        return registry -> {
            ScheduledThreadPoolExecutor executor = schedulerProvider.getObject().getScheduledThreadPoolExecutor();
            Gauge.builder("kulha.scheduler.active", executor, ScheduledThreadPoolExecutor::getActiveCount)
                    .register(registry);
            Gauge.builder("kulha.scheduler.queued", executor, value -> value.getQueue().size())
                    .register(registry);
            Gauge.builder("kulha.scheduler.pool.size", executor, ScheduledThreadPoolExecutor::getCorePoolSize)
                    .register(registry);
            Gauge.builder("kulha.scheduler.threads", executor, ScheduledThreadPoolExecutor::getPoolSize)
                    .register(registry);
            FunctionCounter.builder("kulha.scheduler.completed", executor, ScheduledThreadPoolExecutor::getCompletedTaskCount)
                    .register(registry);
        };
    }
}
