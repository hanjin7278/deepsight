package com.deepsight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.deepsight.entity.AgentTraceEvent;
import org.apache.ibatis.annotations.Mapper;

/**
 * 智能体执行轨迹事件表数据访问接口。
 */
@Mapper
public interface AgentTraceEventMapper extends BaseMapper<AgentTraceEvent> {
}
