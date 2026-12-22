package com.deepsight.config;

import com.alibaba.cloud.ai.graph.StateGraph;
import com.alibaba.cloud.ai.graph.checkpoint.savers.postgresql.CreateOption;
import com.alibaba.cloud.ai.graph.checkpoint.savers.postgresql.PostgresSaver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import javax.sql.DataSource;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Spring AI Alibaba StateGraph 状态持久化与受控并发线程池配置（适配 2C4G 云主机内存与并发上限）。
 */
@Configuration
public class GraphConfig {

    /**
     * 构建 PostgreSQL Checkpoint 存储器，自动按需创建快照表并与 StateGraph 共享默认 Jackson 序列化器。
     */
    @Bean
    public PostgresSaver postgresSaver(DataSource dataSource) {
        return PostgresSaver.builder()
                .datasource(dataSource)
                .stateSerializer(StateGraph.DEFAULT_JACKSON_SERIALIZER)
                .createOption(CreateOption.CREATE_IF_NOT_EXISTS)
                .build();
    }

    /**
     * 调研图编排主执行线程池（负责异步运行规划阶段与恢复后的调研撰稿阶段）。
     */
    @Bean(name = "researchGraphExecutor")
    public Executor researchGraphExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(3);
        executor.setMaxPoolSize(6);
        executor.setQueueCapacity(24);
        executor.setThreadNamePrefix("ds-graph-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * 并行检索子智能体线程池（供 web_researcher 与 kb_researcher 双路并发调用）。
     */
    @Bean(name = "researchParallelExecutor")
    public Executor researchParallelExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(32);
        executor.setThreadNamePrefix("ds-subagent-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
