package com.deepsight.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.deepsight.entity.ResearchCitation;
import com.deepsight.mapper.ResearchCitationMapper;
import com.deepsight.vo.CitationVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 调研会话编号引用证据池服务：
 * 保证同一会话在并行双路检索及跨请求恢复（Critic 反思补搜）时，
 * 分配严格递增无冲突的引用编号 [1..N]，并对相同 URL 或相同知识切片自动去重复用原编号。
 */
@Service
@RequiredArgsConstructor
public class CitationPoolService {

    private final ResearchCitationMapper citationMapper;
    private final SessionEventHub eventHub;

    /** 按 sessionId 分段加锁，保证并行智能体同时写入证据池时 cite_index 严格单调无唯一键冲突 */
    private final Map<Long, Object> sessionLocks = new ConcurrentHashMap<>();

    /**
     * 向指定会话的证据池注册一条来源（若已存在相同来源则直接复用既有编号），并推送 SSE 事件。
     */
    public CitationVO registerOrReuse(
            Long sessionId,
            String sessionNo,
            String sourceType,
            String title,
            String urlOrDoc,
            String section,
            String snippet,
            double score) {
        Object lock = sessionLocks.computeIfAbsent(sessionId, k -> new Object());
        synchronized (lock) {
            String safeUrlOrDoc = truncate(urlOrDoc, 490);
            String safeSection = section == null ? "" : truncate(section, 250);

            LambdaQueryWrapper<ResearchCitation> dupQuery = new LambdaQueryWrapper<ResearchCitation>()
                    .eq(ResearchCitation::getSessionId, sessionId)
                    .eq(ResearchCitation::getSourceType, sourceType)
                    .eq(ResearchCitation::getUrlOrDoc, safeUrlOrDoc);
            if (!safeSection.isEmpty()) {
                dupQuery.eq(ResearchCitation::getSection, safeSection);
            }
            List<ResearchCitation> existingList = citationMapper.selectList(dupQuery);
            if (!existingList.isEmpty()) {
                return toVO(existingList.get(0));
            }

            List<ResearchCitation> maxRow = citationMapper.selectList(
                    new LambdaQueryWrapper<ResearchCitation>()
                            .eq(ResearchCitation::getSessionId, sessionId)
                            .orderByDesc(ResearchCitation::getCiteIndex)
                            .last("LIMIT 1")
            );
            int nextIndex = maxRow.isEmpty() ? 1 : (maxRow.get(0).getCiteIndex() + 1);

            ResearchCitation entity = new ResearchCitation();
            entity.setSessionId(sessionId);
            entity.setCiteIndex(nextIndex);
            entity.setSourceType(sourceType);
            entity.setTitle(truncate(title == null || title.isBlank() ? safeUrlOrDoc : title, 290));
            entity.setUrlOrDoc(safeUrlOrDoc);
            entity.setSection(safeSection.isEmpty() ? null : safeSection);
            entity.setSnippet(truncate(snippet == null ? "" : snippet, 1200));
            entity.setScore(BigDecimal.valueOf(Math.max(0.0, Math.min(9.9999, score)))
                    .setScale(4, RoundingMode.HALF_UP));
            entity.setCreatedAt(OffsetDateTime.now());
            citationMapper.insert(entity);

            CitationVO vo = toVO(entity);
            eventHub.publishCitationAdded(sessionNo, vo);
            return vo;
        }
    }

    /**
     * 查询指定会话当前的全部编号引用来源（按 cite_index 升序）。
     */
    public List<CitationVO> listBySessionId(Long sessionId) {
        List<ResearchCitation> list = citationMapper.selectList(
                new LambdaQueryWrapper<ResearchCitation>()
                        .eq(ResearchCitation::getSessionId, sessionId)
                        .orderByAsc(ResearchCitation::getCiteIndex)
        );
        return list.stream().map(this::toVO).collect(Collectors.toList());
    }

    /**
     * 会话结束时清理内存分段锁。
     */
    public void releaseSessionLock(Long sessionId) {
        if (sessionId != null) {
            sessionLocks.remove(sessionId);
        }
    }

    /**
     * 将编号证据池格式化为带 <reference_data> 防提示词注入隔离边界的提示词文本。
     */
    public String formatPoolForPrompt(List<CitationVO> citations) {
        if (citations == null || citations.isEmpty()) {
            return "<reference_data>\n当前未检索到外部或私域引用材料。\n</reference_data>";
        }
        StringBuilder sb = new StringBuilder("<reference_data>\n");
        for (CitationVO c : citations) {
            sb.append("[").append(c.getCiteIndex()).append("] ")
                    .append("来源类型=").append(c.getSourceType())
                    .append(" | 标题=").append(c.getTitle())
                    .append(" | 标识=").append(c.getUrlOrDoc());
            if (c.getSection() != null && !c.getSection().isBlank()) {
                sb.append(" | 章节=").append(c.getSection());
            }
            sb.append("\n摘录内容：").append(c.getSnippet()).append("\n\n");
        }
        sb.append("</reference_data>");
        return sb.toString();
    }

    private CitationVO toVO(ResearchCitation entity) {
        return new CitationVO(
                entity.getCiteIndex(),
                entity.getSourceType(),
                entity.getTitle(),
                entity.getUrlOrDoc(),
                entity.getSection(),
                entity.getSnippet(),
                entity.getScore() == null ? null : entity.getScore().doubleValue()
        );
    }

    private String truncate(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        String trimmed = s.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }
}
