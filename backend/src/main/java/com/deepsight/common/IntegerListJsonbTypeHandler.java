package com.deepsight.common;

import org.apache.ibatis.type.MappedTypes;
import tools.jackson.core.type.TypeReference;

import java.util.List;

/**
 * PostgreSQL JSONB 与 {@code List<Integer>} 互转处理器（用于追问消息引用编号列表）。
 */
@MappedTypes(List.class)
public class IntegerListJsonbTypeHandler extends JsonbTypeHandler<List<Integer>> {

    public IntegerListJsonbTypeHandler() {
        super(new TypeReference<List<Integer>>() {
        });
    }
}
