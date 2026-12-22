package com.deepsight.common;

import com.deepsight.dto.ResearchPlan;
import tools.jackson.core.type.TypeReference;

/**
 * 研究大纲对象（ResearchPlan）与 PostgreSQL JSONB 转换处理器。
 */
public class ResearchPlanJsonbTypeHandler extends JsonbTypeHandler<ResearchPlan> {

    public ResearchPlanJsonbTypeHandler() {
        super(new TypeReference<ResearchPlan>() {
        });
    }
}
