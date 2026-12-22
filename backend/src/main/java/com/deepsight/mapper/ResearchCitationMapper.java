package com.deepsight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.deepsight.entity.ResearchCitation;
import org.apache.ibatis.annotations.Mapper;

/**
 * 调研引用来源池表数据访问接口。
 */
@Mapper
public interface ResearchCitationMapper extends BaseMapper<ResearchCitation> {
}
