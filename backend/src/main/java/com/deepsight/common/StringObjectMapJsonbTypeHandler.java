package com.deepsight.common;

import org.apache.ibatis.type.MappedTypes;
import tools.jackson.core.type.TypeReference;

import java.util.Map;

/**
 * PostgreSQL JSONB 与 {@code Map<String, Object>} 互转处理器（用于智能体轨迹事件详情）。
 */
@MappedTypes(Map.class)
public class StringObjectMapJsonbTypeHandler extends JsonbTypeHandler<Map<String, Object>> {

    public StringObjectMapJsonbTypeHandler() {
        super(new TypeReference<Map<String, Object>>() {
        });
    }
}
