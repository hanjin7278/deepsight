package com.deepsight;

import com.deepsight.dto.ResearchPlan;
import com.deepsight.dto.SubQuestionItem;
import com.deepsight.entity.ResearchSession;
import com.deepsight.mapper.ResearchSessionMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M0 冒烟验证 1：MyBatis-Plus 实体与基于 Jackson 3 的 PostgreSQL JSONB 类型处理器双向读写验证。
 */
@SpringBootTest
class MybatisJsonbSmokeTest {

    @Autowired
    private ResearchSessionMapper researchSessionMapper;

    @Test
    void shouldWriteAndReadJsonbFieldsWithJackson3TypeHandler() {
        String sessionNo = "m0_jsonb_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

        ResearchPlan plan = new ResearchPlan(
                "对比 Spring AI Alibaba 与 LangGraph 的核心图编排模型",
                List.of(
                        new SubQuestionItem(1, "StateGraph 状态合并策略如何定义？", "KB", true),
                        new SubQuestionItem(2, "PostgresSaver 如何做跨请求断点恢复？", "WEB", true)
                )
        );

        ResearchSession session = new ResearchSession();
        session.setSessionNo(sessionNo);
        session.setUserId(1L);
        session.setClientIp("127.0.0.1");
        session.setTopic("Spring AI Alibaba vs LangGraph");
        session.setSearchModes(List.of("WEB", "KB"));
        session.setPlanJson(plan);
        session.setStatus("WAITING_APPROVAL");
        session.setReflectionCount(0);
        session.setModelCallCount(1);
        session.setTotalTokens(512L);
        session.setDurationMs(1200L);

        researchSessionMapper.insert(session);
        assertThat(session.getId()).isNotNull();

        try {
            ResearchSession loaded = researchSessionMapper.selectById(session.getId());
            assertThat(loaded).isNotNull();
            assertThat(loaded.getSearchModes()).containsExactly("WEB", "KB");
            assertThat(loaded.getPlanJson()).isNotNull();
            assertThat(loaded.getPlanJson().getObjective()).isEqualTo(plan.getObjective());
            assertThat(loaded.getPlanJson().getSubQuestions()).hasSize(2);
            assertThat(loaded.getPlanJson().getSubQuestions().get(0).getQuestion())
                    .contains("StateGraph");
        } finally {
            researchSessionMapper.deleteById(session.getId());
        }
    }
}
