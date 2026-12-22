package com.deepsight.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 规划智能体生成并由用户确认的研究大纲对象（POJO，不使用 record）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResearchPlan implements Serializable {

    /** 课题核心研究目标简述 */
    private String objective;

    /** 拆解出的子课题列表 */
    private List<SubQuestionItem> subQuestions = new ArrayList<>();
}
