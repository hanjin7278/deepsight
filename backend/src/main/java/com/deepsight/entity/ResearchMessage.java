package com.deepsight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.deepsight.common.IntegerListJsonbTypeHandler;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 调研报告多轮追问消息实体类，对应数据库表 research_message。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName(value = "research_message", autoResultMap = true)
public class ResearchMessage {

    /** 消息自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属调研会话 ID，关联 research_session.id */
    private Long sessionId;

    /** 消息角色：USER 用户提问；ASSISTANT 智能体回答 */
    private String role;

    /** 消息文本内容 */
    private String content;

    /** 本条回答引用的角标编号列表 JSONB */
    @TableField(typeHandler = IntegerListJsonbTypeHandler.class)
    private List<Integer> citationsJson;

    /** 本轮消息消耗的 Token 数量 */
    private Integer tokens;

    /** 消息创建时间 */
    private OffsetDateTime createdAt;
}
