package com.deepsight.service.tool;

import com.deepsight.dto.WebSearchResultItem;
import com.deepsight.service.CitationPoolService;
import com.deepsight.service.SessionEventHub;
import com.deepsight.service.WebSearchService;
import com.deepsight.vo.CitationVO;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 会话级联网搜索与安全网页抓取工具（绑定单次调研会话上下文，供 web_researcher ReactAgent 调用）：
 * 自动将外部网页来源登记至会话编号引用池 [1..N]，并通过 <reference_data> 隔离外部不可信文本。
 */
public class SessionWebResearchTool {

    private final Long sessionId;
    private final String sessionNo;
    private final WebSearchService webSearchService;
    private final CitationPoolService citationPoolService;
    private final SessionEventHub eventHub;
    private final AtomicInteger searchCalls = new AtomicInteger(0);
    private final AtomicInteger fetchCalls = new AtomicInteger(0);

    public SessionWebResearchTool(
            Long sessionId,
            String sessionNo,
            WebSearchService webSearchService,
            CitationPoolService citationPoolService,
            SessionEventHub eventHub) {
        this.sessionId = sessionId;
        this.sessionNo = sessionNo;
        this.webSearchService = webSearchService;
        this.citationPoolService = citationPoolService;
        this.eventHub = eventHub;
    }

    /**
     * 搜索公开互联网获取最新技术文章、开源仓库与行业资讯摘要。
     */
    @Tool(description = "在公开互联网上搜索相关技术资料、开源项目动态与行业实践，返回已分配 [n] 引用编号的网页摘要")
    public String webSearch(
            @ToolParam(description = "精炼的联网搜索关键词，例如 'Spring AI Alibaba StateGraph multi agent'") String query) {
        if (searchCalls.incrementAndGet() > 3) {
            return "已达到本轮联网搜索次数上限，请基于已有结果归纳总结。";
        }
        long t0 = System.currentTimeMillis();
        List<WebSearchResultItem> items = webSearchService.search(query, 3);
        long costMs = System.currentTimeMillis() - t0;

        eventHub.recordAndPublishTrace(
                sessionId, sessionNo, "web_researcher", "TOOL_CALL",
                Map.of("tool", "webSearch", "query", query, "hitCount", items.size()),
                0, costMs
        );

        if (items.isEmpty()) {
            return "未检索到公开网页结果。";
        }
        StringBuilder out = new StringBuilder("<reference_data>\n");
        for (WebSearchResultItem item : items) {
            CitationVO cite = citationPoolService.registerOrReuse(
                    sessionId, sessionNo, "WEB",
                    item.getTitle(), item.getUrl(), null,
                    item.getSnippet(), item.getScore()
            );
            out.append("[").append(cite.getCiteIndex()).append("] ")
                    .append(item.getTitle()).append(" (").append(item.getUrl()).append("):\n")
                    .append(item.getSnippet()).append("\n\n");
        }
        out.append("</reference_data>");
        return out.toString();
    }

    /**
     * 安全抓取单个公开网页的正文摘录（自动执行 SSRF 防护拦截内网 IP）。
     */
    @Tool(description = "抓取指定公开网页 URL 的正文纯文本详情（仅在搜索摘要信息不足以回答核心细节时对高价值 URL 调用最多 1 次）")
    public String fetchWebPage(
            @ToolParam(description = "公开网页 http/https URL") String url,
            @ToolParam(description = "该网页的标题简述") String title) {
        if (fetchCalls.incrementAndGet() > 2) {
            return "已达到本轮网页正文深抓上限，请停止抓取并总结。";
        }
        long t0 = System.currentTimeMillis();
        String text = webSearchService.fetchWebPageText(url);
        long costMs = System.currentTimeMillis() - t0;

        eventHub.recordAndPublishTrace(
                sessionId, sessionNo, "web_researcher", "TOOL_CALL",
                Map.of("tool", "fetchWebPage", "url", url, "chars", text.length()),
                0, costMs
        );

        if (!text.startsWith("抓取网页失败") && !text.startsWith("网页访问返回状态码")) {
            CitationVO cite = citationPoolService.registerOrReuse(
                    sessionId, sessionNo, "WEB",
                    title, url, "网页正文深抓",
                    text, 0.92
            );
            return "<reference_data>\n[" + cite.getCiteIndex() + "] 网页正文摘录：\n" + text + "\n</reference_data>";
        }
        return text;
    }
}
