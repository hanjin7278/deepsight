package com.deepsight;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数据库表与字段中文注释完整性校验测试：
 * 扫描全部自建业务表，任何表或字段缺失中文 COMMENT 均直接阻断构建。
 */
@SpringBootTest
class SchemaCommentTest {

    /** DeepSight V1 全部自建业务表清单（不含 Flyway 与 PostgresSaver 框架内部表） */
    private static final List<String> EXPECTED_TABLES = List.of(
            "sys_user",
            "sys_login_log",
            "kb_document",
            "kb_vector",
            "research_session",
            "research_citation",
            "research_message",
            "agent_trace_event"
    );

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void allCustomTablesAndColumnsMustHaveChineseComments() {
        for (String tableName : EXPECTED_TABLES) {
            String tableComment = jdbcTemplate.queryForObject(
                    """
                    SELECT obj_description(c.oid)
                    FROM pg_class c
                    JOIN pg_namespace n ON n.oid = c.relnamespace
                    WHERE n.nspname = 'public' AND c.relname = ?
                    """,
                    String.class,
                    tableName
            );
            assertThat(tableComment)
                    .as("表 [%s] 必须包含非空中文注释", tableName)
                    .isNotBlank();

            List<Map<String, Object>> missingColumns = jdbcTemplate.queryForList(
                    """
                    SELECT a.attname AS column_name
                    FROM pg_attribute a
                    JOIN pg_class c ON c.oid = a.attrelid
                    JOIN pg_namespace n ON n.oid = c.relnamespace
                    WHERE n.nspname = 'public'
                      AND c.relname = ?
                      AND a.attnum > 0
                      AND NOT a.attisdropped
                      AND COALESCE(col_description(c.oid, a.attnum), '') = ''
                    """,
                    tableName
            );
            assertThat(missingColumns)
                    .as("表 [%s] 存在未编写 COMMENT 的字段: %s", tableName, missingColumns)
                    .isEmpty();
        }
    }
}
