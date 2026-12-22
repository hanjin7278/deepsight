package com.deepsight.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时自动按内容哈希增量同步预置私域知识库文档：
 * 内容未变化时直接跳过（耗时 < 50ms），仅首次或文档修订后触发向量化入库。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KnowledgeBootstrapRunner implements ApplicationRunner {

    private final KnowledgeService knowledgeService;

    @Value("${deepsight.kb.auto-index-on-startup:true}")
    private boolean autoIndexOnStartup;

    @Override
    public void run(ApplicationArguments args) {
        if (!autoIndexOnStartup) {
            return;
        }
        int updated = knowledgeService.syncBuiltInDocuments();
        if (updated > 0) {
            log.info("启动增量同步私域知识库完成，本次新增/更新文档数: {}", updated);
        }
    }
}
