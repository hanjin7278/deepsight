package com.deepsight.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.deepsight.entity.KbDocument;
import org.apache.ibatis.annotations.Mapper;

/**
 * 私域知识库文档表 Mapper 接口。
 */
@Mapper
public interface KbDocumentMapper extends BaseMapper<KbDocument> {
}
