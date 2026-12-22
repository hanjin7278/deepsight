-- ============================================================================
-- DeepSight V1 初始化数据库结构（PostgreSQL 16 + pgvector）
-- 约定：所有业务表与字段均须提供清晰的中文 COMMENT 注释，状态字段须说明全部枚举值
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS vector;

-- ----------------------------------------------------------------------------
-- 1. 系统用户表（管理员与面试体验账号）
-- ----------------------------------------------------------------------------
CREATE TABLE sys_user (
    id                     BIGSERIAL    PRIMARY KEY,
    username               VARCHAR(64)  NOT NULL,
    password_hash          VARCHAR(100) NOT NULL,
    nickname               VARCHAR(64),
    role                   VARCHAR(16)  NOT NULL DEFAULT 'GUEST',
    status                 VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    expire_at              TIMESTAMPTZ,
    daily_session_limit    INT,
    daily_chat_limit       INT,
    daily_model_call_limit INT,
    password_updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_login_at          TIMESTAMPTZ,
    last_login_ip          VARCHAR(64),
    remark                 VARCHAR(255),
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_user_username UNIQUE (username),
    CONSTRAINT ck_sys_user_role     CHECK (role IN ('ADMIN', 'GUEST')),
    CONSTRAINT ck_sys_user_status   CHECK (status IN ('ENABLED', 'DISABLED'))
);

COMMENT ON TABLE  sys_user                        IS '系统用户表：存储管理员账号与发给面试官的体验账号';
COMMENT ON COLUMN sys_user.id                     IS '用户自增主键';
COMMENT ON COLUMN sys_user.username               IS '登录用户名，全局唯一';
COMMENT ON COLUMN sys_user.password_hash          IS '登录密码的 BCrypt 哈希值，严禁存储明文';
COMMENT ON COLUMN sys_user.nickname               IS '用户显示名称，如"面试体验官"';
COMMENT ON COLUMN sys_user.role                   IS '用户角色：ADMIN 管理员（可维护账号与知识库）；GUEST 体验用户（可使用调研工作台）';
COMMENT ON COLUMN sys_user.status                 IS '账号状态：ENABLED 启用；DISABLED 禁用（禁止登录并踢下线已有会话）';
COMMENT ON COLUMN sys_user.expire_at              IS '账号过期时间，为空表示永不过期；到期后禁止登录';
COMMENT ON COLUMN sys_user.daily_session_limit    IS '该账号每日可发起调研次数上限，为空则采用全局默认配置';
COMMENT ON COLUMN sys_user.daily_chat_limit       IS '该账号每日可发起报告追问次数上限，为空则采用全局默认配置';
COMMENT ON COLUMN sys_user.daily_model_call_limit IS '该账号每日可消耗的大模型调用次数上限，为空则采用全局默认配置';
COMMENT ON COLUMN sys_user.password_updated_at    IS '最近一次设置或重置密码的时间';
COMMENT ON COLUMN sys_user.last_login_at          IS '最近一次登录成功时间';
COMMENT ON COLUMN sys_user.last_login_ip          IS '最近一次登录成功的客户端 IP';
COMMENT ON COLUMN sys_user.remark                 IS '备注说明，如发放对象或用途记录';
COMMENT ON COLUMN sys_user.created_at             IS '记录创建时间';
COMMENT ON COLUMN sys_user.updated_at             IS '记录最后更新时间';

-- ----------------------------------------------------------------------------
-- 2. 系统登录审计日志表
-- ----------------------------------------------------------------------------
CREATE TABLE sys_login_log (
    id          BIGSERIAL    PRIMARY KEY,
    user_id     BIGINT,
    username    VARCHAR(64)  NOT NULL,
    client_ip   VARCHAR(64)  NOT NULL,
    user_agent  VARCHAR(512),
    success     BOOLEAN      NOT NULL,
    fail_reason VARCHAR(128),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_sys_login_log_created_at ON sys_login_log (created_at DESC);
CREATE INDEX idx_sys_login_log_username   ON sys_login_log (username, created_at DESC);

COMMENT ON TABLE  sys_login_log             IS '系统登录审计日志表：记录成功与失败的登录请求';
COMMENT ON COLUMN sys_login_log.id          IS '日志自增主键';
COMMENT ON COLUMN sys_login_log.user_id     IS '关联用户 ID，用户名不存在时为空';
COMMENT ON COLUMN sys_login_log.username    IS '尝试登录的用户名';
COMMENT ON COLUMN sys_login_log.client_ip   IS '客户端真实 IP 地址';
COMMENT ON COLUMN sys_login_log.user_agent  IS '浏览器或客户端 User-Agent 标识';
COMMENT ON COLUMN sys_login_log.success     IS '是否登录成功：true 成功；false 失败';
COMMENT ON COLUMN sys_login_log.fail_reason IS '登录失败原因说明，成功时为空';
COMMENT ON COLUMN sys_login_log.created_at  IS '登录发生时间';

-- ----------------------------------------------------------------------------
-- 3. 私域知识库文档主表
-- ----------------------------------------------------------------------------
CREATE TABLE kb_document (
    id           BIGSERIAL    PRIMARY KEY,
    doc_code     VARCHAR(64)  NOT NULL,
    title        VARCHAR(200) NOT NULL,
    category     VARCHAR(64)  NOT NULL DEFAULT 'GENERAL',
    source_path  VARCHAR(255),
    content_md   TEXT         NOT NULL,
    content_hash VARCHAR(64)  NOT NULL,
    chunk_count  INT          NOT NULL DEFAULT 0,
    status       VARCHAR(16)  NOT NULL DEFAULT 'READY',
    indexed_at   TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_kb_document_doc_code UNIQUE (doc_code),
    CONSTRAINT ck_kb_document_status   CHECK (status IN ('INDEXING', 'READY', 'FAILED'))
);

COMMENT ON TABLE  kb_document              IS '私域知识库文档主表：管理原始 Markdown 文档与向量索引状态';
COMMENT ON COLUMN kb_document.id           IS '文档自增主键';
COMMENT ON COLUMN kb_document.doc_code     IS '文档唯一业务编码，如 spring-ai-alibaba-guide';
COMMENT ON COLUMN kb_document.title        IS '文档标题';
COMMENT ON COLUMN kb_document.category     IS '文档分类，如 AGENT_FRAMEWORK、RAG_PRACTICE、MCP_SPEC、HIGH_CONCURRENCY';
COMMENT ON COLUMN kb_document.source_path  IS '预置文档的相对路径，管理端上传文档时可为空';
COMMENT ON COLUMN kb_document.content_md   IS 'Markdown 原文内容';
COMMENT ON COLUMN kb_document.content_hash IS '原文 SHA-256 摘要，用于启动时判断是否需要重新向量化';
COMMENT ON COLUMN kb_document.chunk_count  IS '切分并写入向量表的切片数量';
COMMENT ON COLUMN kb_document.status       IS '索引状态：INDEXING 向量化处理中；READY 已就绪可检索；FAILED 索引失败';
COMMENT ON COLUMN kb_document.indexed_at   IS '最近一次完成向量化入库的时间';
COMMENT ON COLUMN kb_document.created_at   IS '创建时间';
COMMENT ON COLUMN kb_document.updated_at   IS '最后更新时间';

-- ----------------------------------------------------------------------------
-- 4. 私域知识库向量切片表（由 Spring AI PgVectorStore 读写 + 原生 SQL 全文检索）
-- ----------------------------------------------------------------------------
CREATE TABLE kb_vector (
    id        UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    content   TEXT         NOT NULL,
    metadata  JSONB        NOT NULL DEFAULT '{}'::jsonb,
    embedding vector(1024) NOT NULL
);

CREATE INDEX idx_kb_vector_embedding_hnsw ON kb_vector USING hnsw (embedding vector_cosine_ops);
CREATE INDEX idx_kb_vector_content_fts    ON kb_vector USING gin (to_tsvector('simple', content));
CREATE INDEX idx_kb_vector_metadata_gin   ON kb_vector USING gin (metadata);

COMMENT ON TABLE  kb_vector           IS '知识库向量切片表：供 Spring AI PgVectorStore 语义检索与 PostgreSQL 全文混合检索共用';
COMMENT ON COLUMN kb_vector.id        IS '切片 UUID 主键';
COMMENT ON COLUMN kb_vector.content   IS '章节级切分后的文本内容';
COMMENT ON COLUMN kb_vector.metadata  IS '切片元数据 JSONB，包含 doc_code、title、category、breadcrumb（章节面包屑）等';
COMMENT ON COLUMN kb_vector.embedding IS 'DashScope text-embedding-v3 生成的 1024 维稠密向量';

-- ----------------------------------------------------------------------------
-- 5. 深度调研会话主表
-- ----------------------------------------------------------------------------
CREATE TABLE research_session (
    id               BIGSERIAL    PRIMARY KEY,
    session_no       VARCHAR(64)  NOT NULL,
    user_id          BIGINT       NOT NULL,
    client_ip        VARCHAR(64)  NOT NULL,
    topic            VARCHAR(300) NOT NULL,
    search_modes     JSONB        NOT NULL DEFAULT '["WEB", "KB"]'::jsonb,
    plan_json        JSONB,
    status           VARCHAR(32)  NOT NULL DEFAULT 'PLANNING',
    reflection_count INT          NOT NULL DEFAULT 0,
    report_md        TEXT,
    error_message    VARCHAR(500),
    model_call_count INT          NOT NULL DEFAULT 0,
    total_tokens     BIGINT       NOT NULL DEFAULT 0,
    duration_ms      BIGINT       NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_research_session_no     UNIQUE (session_no),
    CONSTRAINT ck_research_session_status CHECK (
        status IN ('PLANNING', 'WAITING_APPROVAL', 'RESEARCHING', 'WRITING', 'COMPLETED', 'FAILED')
    )
);

CREATE INDEX idx_research_session_user_created ON research_session (user_id, created_at DESC);

COMMENT ON TABLE  research_session                  IS '深度调研会话主表：记录一次多智能体调研的全生命周期与结果报告';
COMMENT ON COLUMN research_session.id               IS '会话自增主键';
COMMENT ON COLUMN research_session.session_no       IS '对外会话编号（同时作为 StateGraph Checkpoint 的 threadId）';
COMMENT ON COLUMN research_session.user_id          IS '发起调研的用户 ID，关联 sys_user.id';
COMMENT ON COLUMN research_session.client_ip        IS '发起调研时的客户端真实 IP';
COMMENT ON COLUMN research_session.topic            IS '用户输入的调研课题';
COMMENT ON COLUMN research_session.search_modes     IS '启用的检索源列表 JSONB，可选值 WEB（全网搜索）、KB（私域知识库）';
COMMENT ON COLUMN research_session.plan_json        IS '研究大纲 JSONB（包含子问题列表及人工确认后的调整结果）';
COMMENT ON COLUMN research_session.status           IS '会话状态：PLANNING 拆解大纲中；WAITING_APPROVAL 等待人工确认大纲；RESEARCHING 并行检索与审校中；WRITING 流式撰稿中；COMPLETED 已完成；FAILED 执行失败';
COMMENT ON COLUMN research_session.reflection_count IS '审校节点触发补充检索的反思轮数';
COMMENT ON COLUMN research_session.report_md        IS '最终生成的带 [n] 引用角标的 Markdown 研究报告';
COMMENT ON COLUMN research_session.error_message    IS '执行失败时的简要错误原因，正常完成时为空';
COMMENT ON COLUMN research_session.model_call_count IS '本次调研累计调用大模型的次数';
COMMENT ON COLUMN research_session.total_tokens     IS '本次调研累计消耗的 Token 总数';
COMMENT ON COLUMN research_session.duration_ms      IS '本次调研端到端执行耗时（毫秒，不含人工等待确认时间）';
COMMENT ON COLUMN research_session.created_at       IS '会话创建时间';
COMMENT ON COLUMN research_session.updated_at       IS '会话最后更新时间';

-- ----------------------------------------------------------------------------
-- 6. 调研引用来源池表（编号证据池，防止模型编造链接）
-- ----------------------------------------------------------------------------
CREATE TABLE research_citation (
    id          BIGSERIAL    PRIMARY KEY,
    session_id  BIGINT       NOT NULL REFERENCES research_session (id) ON DELETE CASCADE,
    cite_index  INT          NOT NULL,
    source_type VARCHAR(16)  NOT NULL,
    title       VARCHAR(300) NOT NULL,
    url_or_doc  VARCHAR(500) NOT NULL,
    section     VARCHAR(255),
    snippet     TEXT         NOT NULL,
    score       NUMERIC(6,4),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_research_citation_seq  UNIQUE (session_id, cite_index),
    CONSTRAINT ck_research_citation_type CHECK (source_type IN ('WEB', 'KB'))
);

COMMENT ON TABLE  research_citation             IS '调研引用来源池表：为每条检索到的证据分配递增编号 [1..N]，供报告溯源';
COMMENT ON COLUMN research_citation.id          IS '引用自增主键';
COMMENT ON COLUMN research_citation.session_id  IS '所属调研会话 ID，关联 research_session.id';
COMMENT ON COLUMN research_citation.cite_index  IS '会话内递增引用编号（对应报告正文中的 [1]、[2] 角标）';
COMMENT ON COLUMN research_citation.source_type IS '来源类型：WEB 外部网页；KB 私域知识库切片';
COMMENT ON COLUMN research_citation.title       IS '网页标题或知识库文档标题';
COMMENT ON COLUMN research_citation.url_or_doc  IS '外部网页 URL 或私域知识库 doc_code';
COMMENT ON COLUMN research_citation.section     IS '知识库章节面包屑路径，外部网页可为空';
COMMENT ON COLUMN research_citation.snippet     IS '命中的核心正文摘录片段';
COMMENT ON COLUMN research_citation.score       IS '检索相关性或融合排序得分';
COMMENT ON COLUMN research_citation.created_at  IS '记录创建时间';

-- ----------------------------------------------------------------------------
-- 7. 调研报告多轮追问消息表
-- ----------------------------------------------------------------------------
CREATE TABLE research_message (
    id             BIGSERIAL   PRIMARY KEY,
    session_id     BIGINT      NOT NULL REFERENCES research_session (id) ON DELETE CASCADE,
    role           VARCHAR(16) NOT NULL,
    content        TEXT        NOT NULL,
    citations_json JSONB       NOT NULL DEFAULT '[]'::jsonb,
    tokens         INT         NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_research_message_role CHECK (role IN ('USER', 'ASSISTANT'))
);

CREATE INDEX idx_research_message_session ON research_message (session_id, id ASC);

COMMENT ON TABLE  research_message                IS '调研报告追问消息表：存储报告完成后的同上下文多轮问答记录';
COMMENT ON COLUMN research_message.id             IS '消息自增主键';
COMMENT ON COLUMN research_message.session_id     IS '所属调研会话 ID，关联 research_session.id';
COMMENT ON COLUMN research_message.role           IS '消息角色：USER 用户提问；ASSISTANT 智能体回答';
COMMENT ON COLUMN research_message.content        IS '消息文本内容';
COMMENT ON COLUMN research_message.citations_json IS '本条回答引用的编号列表 JSONB';
COMMENT ON COLUMN research_message.tokens         IS '本轮消息消耗的 Token 数量';
COMMENT ON COLUMN research_message.created_at     IS '消息创建时间';

-- ----------------------------------------------------------------------------
-- 8. 智能体执行轨迹事件表（供右侧拓扑透视面板回放）
-- ----------------------------------------------------------------------------
CREATE TABLE agent_trace_event (
    id           BIGSERIAL   PRIMARY KEY,
    session_id   BIGINT      NOT NULL REFERENCES research_session (id) ON DELETE CASCADE,
    seq_no       INT         NOT NULL,
    node_name    VARCHAR(64) NOT NULL,
    event_type   VARCHAR(32) NOT NULL,
    payload_json JSONB       NOT NULL DEFAULT '{}'::jsonb,
    tokens       INT         NOT NULL DEFAULT 0,
    duration_ms  BIGINT      NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_agent_trace_event_session ON agent_trace_event (session_id, seq_no ASC);

COMMENT ON TABLE  agent_trace_event              IS '智能体执行轨迹事件表：记录图节点流转、工具调用、审校反思等可观测事件';
COMMENT ON COLUMN agent_trace_event.id           IS '事件自增主键';
COMMENT ON COLUMN agent_trace_event.session_id   IS '所属调研会话 ID，关联 research_session.id';
COMMENT ON COLUMN agent_trace_event.seq_no       IS '会话内递增事件序号';
COMMENT ON COLUMN agent_trace_event.node_name    IS '触发事件的图节点或智能体名称，如 planner、web_researcher、critic、writer';
COMMENT ON COLUMN agent_trace_event.event_type   IS '事件类型，如 NODE_START、NODE_END、TOOL_CALL、HITL_PAUSE、CRITIQUE_RETRY、ERROR';
COMMENT ON COLUMN agent_trace_event.payload_json IS '事件详情 JSONB（工具入参摘要、检索命中数、审校理由等）';
COMMENT ON COLUMN agent_trace_event.tokens       IS '该步骤消耗的大模型 Token 数';
COMMENT ON COLUMN agent_trace_event.duration_ms  IS '该步骤执行耗时（毫秒）';
COMMENT ON COLUMN agent_trace_event.created_at   IS '事件记录时间';
