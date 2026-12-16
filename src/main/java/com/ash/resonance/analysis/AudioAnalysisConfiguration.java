package com.ash.resonance.analysis;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.util.concurrent.Executor;

@Configuration
@EnableScheduling
public class AudioAnalysisConfiguration {
    @Bean("audioAnalysisExecutor")
    public Executor audioAnalysisExecutor(AudioAnalysisProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getWorkerCount());
        executor.setMaxPoolSize(properties.getWorkerCount());
        executor.setQueueCapacity(0);
        executor.setThreadNamePrefix("audio-analysis-");
        executor.setWaitForTasksToCompleteOnShutdown(false);
        return executor;
    }

    @Bean
    public TaskScheduler audioAnalysisLeaseScheduler(AudioAnalysisProperties properties) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(properties.getWorkerCount());
        scheduler.setThreadNamePrefix("audio-analysis-lease-");
        scheduler.setDaemon(true);
        return scheduler;
    }
}