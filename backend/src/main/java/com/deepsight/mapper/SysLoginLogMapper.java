package com.deepsight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.deepsight.entity.SysLoginLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统登录审计日志表 Mapper 接口。
 */
@Mapper
public interface SysLoginLogMapper extends BaseMapper<SysLoginLog> {
}
