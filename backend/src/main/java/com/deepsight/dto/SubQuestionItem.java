package com.deepsight.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 研究大纲中的单个子课题项（POJO，支持存入数据库 JSONB 及 StateGraph 状态快照）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SubQuestionItem implements Serializable {

    /** 子课题顺序编号（如 1、2、3） */
    private Integer index;

    /** 子课题具体问题描述 */
    private String question;

    /** 建议检索方向说明（如 WEB / KB） */
    private String searchHint;

    /** 用户在大纲确认环节是否保留该子课题 */
    private Boolean enabled;
}
