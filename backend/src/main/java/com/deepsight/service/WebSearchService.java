package com.deepsight.service;

import com.deepsight.common.SafeUrlGuard;
import com.deepsight.config.WebSearchProperties;
import com.deepsight.dto.WebSearchResultItem;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 联网搜索与安全网页正文抓取服务：
 * 1) 优先按配置使用 Bocha（国内直连友好）或 Tavily 专业 AI 搜索 API；
 * 2) 未配置商用 Key 时，自动降级至 Bing RSS + GitHub 公开检索通道，保障开箱即用；
 * 3) 提供经 SafeUrlGuard SSRF 防护校验的外部网页正文提取能力（类 MCP Fetch Server 能力）。
 */
@Slf4j
@Service
public class WebSearchService {

    private static final int MAX_FETCH_CHARS = 2400;
    private static final Pattern RSS_ITEM_PATTERN = Pattern.compile("<item>([\\s\\S]*?)</item>");
    private static final Pattern TITLE_TAG_PATTERN = Pattern.compile("<title>([\\s\\S]*?)</title>");
    private static final Pattern LINK_TAG_PATTERN = Pattern.compile("<link>([\\s\\S]*?)</link>");
    private static final Pattern DESC_TAG_PATTERN = Pattern.compile("<description>([\\s\\S]*?)</description>");

    private final WebSearchProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public WebSearchService(WebSearchProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(3000, properties.getTimeoutMs())))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /**
     * 执行外部全网检索，返回带标题、真实 URL 与摘要的结果列表。
     */
    public List<WebSearchResultItem> search(String query, int maxResults) {
        int limit = Math.min(Math.max(1, maxResults), 6);
        String mode = properties.getProvider() == null ? "auto" : properties.getProvider().trim().toLowerCase();

        try {
            if (("bocha".equals(mode) || "auto".equals(mode)) && hasText(properties.getBochaApiKey())) {
                List<WebSearchResultItem> items = searchViaBocha(query, limit);
                if (!items.isEmpty()) {
                    return items;
                }
            }
            if (("tavily".equals(mode) || "auto".equals(mode)) && hasText(properties.getTavilyApiKey())) {
                List<WebSearchResultItem> items = searchViaTavily(query, limit);
                if (!items.isEmpty()) {
                    return items;
                }
            }
            List<WebSearchResultItem> bingItems = searchViaBingRss(query, limit);
            if (!bingItems.isEmpty()) {
                return bingItems;
            }
            return searchViaGitHubPublic(query, limit);
        } catch (Exception ex) {
            log.warn("全网检索发生异常，回退公开兜底通道: query={}, err={}", query, ex.getMessage());
            return searchViaGitHubPublic(query, limit);
        }
    }

    /**
     * 安全抓取公开网页正文纯文本（拦截 SSRF 与重定向跳板，清洗 HTML 脚本标签，截断最大长度）。
     */
    public String fetchWebPageText(String url) {
        URI safeUri = SafeUrlGuard.validateExternalUrl(url);
        try {
            HttpRequest req = HttpRequest.newBuilder(safeUri)
                    .timeout(Duration.ofMillis(Math.max(3000, properties.getTimeoutMs())))
                    .header("User-Agent", "DeepSightResearchBot/1.0 (+https://deepsight.ai)")
                    .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.5")
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            // 若遇到 301/302 重定向，再次校验跳转目标地址防止利用公开域名重定向至 169.254.169.254
            if (resp.statusCode() >= 300 && resp.statusCode() < 400) {
                String location = resp.headers().firstValue("Location").orElse("");
                if (!location.isBlank()) {
                    URI redirected = safeUri.resolve(location);
                    SafeUrlGuard.validateExternalUrl(redirected.toString());
                    HttpRequest req2 = HttpRequest.newBuilder(redirected)
                            .timeout(Duration.ofMillis(Math.max(3000, properties.getTimeoutMs())))
                            .header("User-Agent", "DeepSightResearchBot/1.0")
                            .GET()
                            .build();
                    resp = httpClient.send(req2, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                }
            }
            if (resp.statusCode() >= 400) {
                return "网页访问返回状态码 HTTP " + resp.statusCode();
            }
            String cleaned = htmlToPlainText(resp.body());
            if (cleaned.length() > MAX_FETCH_CHARS) {
                return cleaned.substring(0, MAX_FETCH_CHARS) + "...(已截断)";
            }
            return cleaned.isBlank() ? "网页未提取到有效正文文本" : cleaned;
        } catch (Exception ex) {
            log.warn("抓取外部网页失败: url={}, err={}", url, ex.getMessage());
            return "抓取网页失败: " + ex.getMessage();
        }
    }

    private List<WebSearchResultItem> searchViaBocha(String query, int limit) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "query", query,
                "summary", true,
                "count", limit
        ));
        HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.bochaai.com/v1/web-search"))
                .timeout(Duration.ofMillis(properties.getTimeoutMs()))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + properties.getBochaApiKey().trim())
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) {
            return List.of();
        }
        JsonNode root = objectMapper.readTree(resp.body());
        JsonNode values = root.path("data").path("webPages").path("value");
        List<WebSearchResultItem> list = new ArrayList<>();
        if (values.isArray()) {
            int idx = 0;
            for (JsonNode node : values) {
                String url = node.path("url").asText("");
                String title = node.path("name").asText("");
                String summary = node.path("summary").asText(node.path("snippet").asText(""));
                if (!url.isBlank() && !title.isBlank()) {
                    list.add(new WebSearchResultItem(title, url, trimSnippet(summary), Math.max(0.5, 0.95 - idx * 0.05)));
                    idx++;
                }
            }
        }
        return list;
    }

    private List<WebSearchResultItem> searchViaTavily(String query, int limit) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "api_key", properties.getTavilyApiKey().trim(),
                "query", query,
                "max_results", limit
        ));
        HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.tavily.com/search"))
                .timeout(Duration.ofMillis(properties.getTimeoutMs()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) {
            return List.of();
        }
        JsonNode results = objectMapper.readTree(resp.body()).path("results");
        List<WebSearchResultItem> list = new ArrayList<>();
        if (results.isArray()) {
            for (JsonNode node : results) {
                String url = node.path("url").asText("");
                String title = node.path("title").asText("");
                String content = node.path("content").asText("");
                double score = node.path("score").asDouble(0.8);
                if (!url.isBlank() && !title.isBlank()) {
                    list.add(new WebSearchResultItem(title, url, trimSnippet(content), score));
                }
            }
        }
        return list;
    }

    private List<WebSearchResultItem> searchViaBingRss(String query, int limit) {
        try {
            String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
            URI uri = URI.create("https://cn.bing.com/search?q=" + encoded + "&format=rss");
            HttpRequest req = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofMillis(properties.getTimeoutMs()))
                    .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36")
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200 || resp.body() == null) {
                return List.of();
            }
            List<WebSearchResultItem> items = new ArrayList<>();
            Matcher m = RSS_ITEM_PATTERN.matcher(resp.body());
            int idx = 0;
            while (m.find() && items.size() < limit) {
                String block = m.group(1);
                String title = unescapeXml(extractTag(TITLE_TAG_PATTERN, block));
                String link = unescapeXml(extractTag(LINK_TAG_PATTERN, block));
                String desc = unescapeXml(extractTag(DESC_TAG_PATTERN, block));
                if (!title.isBlank() && link.startsWith("http")) {
                    items.add(new WebSearchResultItem(title, link, trimSnippet(desc), Math.max(0.5, 0.90 - idx * 0.05)));
                    idx++;
                }
            }
            return items;
        } catch (Exception ex) {
            log.debug("Bing RSS 搜索不可用: {}", ex.getMessage());
            return List.of();
        }
    }

    private List<WebSearchResultItem> searchViaGitHubPublic(String query, int limit) {
        try {
            String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
            URI uri = URI.create("https://api.github.com/search/repositories?q=" + encoded + "&per_page=" + limit);
            HttpRequest req = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofMillis(properties.getTimeoutMs()))
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "DeepSightResearchBot/1.0")
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                return List.of();
            }
            JsonNode itemsNode = objectMapper.readTree(resp.body()).path("items");
            List<WebSearchResultItem> list = new ArrayList<>();
            if (itemsNode.isArray()) {
                int idx = 0;
                for (JsonNode item : itemsNode) {
                    String fullName = item.path("full_name").asText("");
                    String htmlUrl = item.path("html_url").asText("");
                    String desc = item.path("description").asText("");
                    int stars = item.path("stargazers_count").asInt(0);
                    if (!fullName.isBlank() && !htmlUrl.isBlank()) {
                        String snippet = "GitHub 开源项目 (" + stars + " Stars): " + desc;
                        list.add(new WebSearchResultItem(fullName, htmlUrl, trimSnippet(snippet), Math.max(0.5, 0.85 - idx * 0.05)));
                        idx++;
                    }
                }
            }
            return list;
        } catch (Exception ex) {
            log.debug("GitHub 公开检索不可用: {}", ex.getMessage());
            return List.of();
        }
    }

    String htmlToPlainText(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        String noScript = html
                .replaceAll("(?is)<script[^>]*>.*?</script>", " ")
                .replaceAll("(?is)<style[^>]*>.*?</style>", " ")
                .replaceAll("(?is)<noscript[^>]*>.*?</noscript>", " ")
                .replaceAll("(?is)<!--.*?-->", " ");
        String plain = noScript.replaceAll("<[^>]+>", " ");
        return unescapeXml(plain).replaceAll("\\s+", " ").trim();
    }

    private String extractTag(Pattern pattern, String block) {
        Matcher m = pattern.matcher(block);
        return m.find() ? m.group(1).trim() : "";
    }

    private String unescapeXml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("<![CDATA[", "")
                .replace("]]>", "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .trim();
    }

    private String trimSnippet(String text) {
        if (text == null) {
            return "";
        }
        String cleaned = text.replaceAll("\\s+", " ").trim();
        return cleaned.length() > 420 ? cleaned.substring(0, 420) + "..." : cleaned;
    }

    private boolean hasText(String s) {
        return s != null && !s.isBlank();
    }
}
