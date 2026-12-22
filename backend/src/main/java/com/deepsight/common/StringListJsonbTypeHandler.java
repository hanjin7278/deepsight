package com.deepsight.common;

import tools.jackson.core.type.TypeReference;

import java.util.List;

/**
 * 字符串列表（List&lt;String&gt;）与 PostgreSQL JSONB 转换处理器。
 */
public class StringListJsonbTypeHandler extends JsonbTypeHandler<List<String>> {

    public StringListJsonbTypeHandler() {
        super(new TypeReference<List<String>>() {
        });
    }
}
