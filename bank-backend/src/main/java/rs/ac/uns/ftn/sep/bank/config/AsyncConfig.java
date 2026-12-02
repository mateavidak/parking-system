package rs.ac.uns.ftn.sep.bank.config;

import java.util.Map;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Executor for PSP callbacks, so the customer is redirected without waiting for the PSP. */
@Configuration
public class AsyncConfig {

    public static final String CALLBACK_EXECUTOR = "pspCallbackExecutor";

    @Bean(name = CALLBACK_EXECUTOR)
    ThreadPoolTaskExecutor pspCallbackExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("psp-callback-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(500);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        // Keeps the correlation id of the request in the callback logs and audit entries.
        executor.setTaskDecorator(task -> {
            Map<String, String> context = MDC.getCopyOfContextMap();
            return () -> {
                if (context != null) {
                    MDC.setContextMap(context);
                }
                try {
                    task.run();
                } finally {
                    MDC.clear();
                }
            };
        });
        return executor;
    }
}
