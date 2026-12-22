package com.deepsight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.deepsight.entity.ResearchMessage;
import org.apache.ibatis.annotations.Mapper;

/**
 * 调研报告多轮追问消息表数据访问接口。
 */
@Mapper
public interface ResearchMessageMapper extends BaseMapper<ResearchMessage> {
}
