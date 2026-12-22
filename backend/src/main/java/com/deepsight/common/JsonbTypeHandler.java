package com.deepsight.common;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.postgresql.util.PGobject;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * 基于 Jackson 3（Spring Boot 4 默认）的 PostgreSQL JSONB 通用类型处理器基类。
 * 说明：MyBatis-Plus 内置的 JacksonTypeHandler 依赖 Jackson 2，在 Spring Boot 4 下不可直接使用，
 * 因此通过本基类及具体类型子类完成 POJO / 集合与 PostgreSQL JSONB 列的双向转换。
 *
 * @param <T> 目标 Java 类型
 */
public abstract class JsonbTypeHandler<T> extends BaseTypeHandler<T> {

    /** 线程安全的全局 Jackson 3 ObjectMapper 实例 */
    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .findAndAddModules()
            .build();

    /** 目标反序列化类型引用 */
    private final TypeReference<T> typeReference;

    protected JsonbTypeHandler(TypeReference<T> typeReference) {
        this.typeReference = typeReference;
    }

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, T parameter, JdbcType jdbcType) throws SQLException {
        PGobject pgObject = new PGobject();
        pgObject.setType("jsonb");
        pgObject.setValue(MAPPER.writeValueAsString(parameter));
        ps.setObject(i, pgObject);
    }

    @Override
    public T getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parseJson(rs.getString(columnName));
    }

    @Override
    public T getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parseJson(rs.getString(columnIndex));
    }

    @Override
    public T getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parseJson(cs.getString(columnIndex));
    }

    private T parseJson(String json) throws SQLException {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, typeReference);
        } catch (RuntimeException ex) {
            throw new SQLException("解析 PostgreSQL JSONB 字段失败: " + json, ex);
        }
    }
}
