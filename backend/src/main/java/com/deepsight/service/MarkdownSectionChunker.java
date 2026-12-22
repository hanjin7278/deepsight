package com.deepsight.service;

import com.deepsight.dto.SectionChunk;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Markdown 结构化章节切分器：
 * 1) 解析顶部可选 YAML Front-Matter（docCode、title、category）；
 * 2) 按 # / ## / ### 标题边界切分并保留完整面包屑路径；
 * 3) 对超长章节按自然段边界附带重叠区二次切分，避免截断语义上下文。
 */
@Component
public class MarkdownSectionChunker {

    /** 单个切片最大目标字符数 */
    private static final int MAX_CHUNK_CHARS = 680;

    /** 超长章节二次切分时的上下文重叠字符数 */
    private static final int OVERLAP_CHARS = 90;

    /**
     * 解析后的文档头与正文对象（POJO）。
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ParsedMarkdown {
        /** Front-Matter 键值属性 */
        private Map<String, String> frontMatter;
        /** 去除 Front-Matter 后的 Markdown 正文 */
        private String body;
    }

    /**
     * 解析 Markdown 顶部的简单 YAML Front-Matter。
     */
    public ParsedMarkdown parseFrontMatter(String rawMarkdown) {
        Map<String, String> meta = new HashMap<>();
        if (rawMarkdown == null) {
            return new ParsedMarkdown(meta, "");
        }
        String normalized = rawMarkdown.replace("\r\n", "\n").trim();
        if (!normalized.startsWith("---\n")) {
            return new ParsedMarkdown(meta, normalized);
        }
        int endIdx = normalized.indexOf("\n---\n", 4);
        if (endIdx < 0) {
            return new ParsedMarkdown(meta, normalized);
        }
        String headerBlock = normalized.substring(4, endIdx);
        for (String line : headerBlock.split("\n")) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                String key = line.substring(0, colon).trim();
                String val = line.substring(colon + 1).trim();
                meta.put(key, val);
            }
        }
        String body = normalized.substring(endIdx + 5).trim();
        return new ParsedMarkdown(meta, body);
    }

    /**
     * 将去除 Front-Matter 后的 Markdown 正文按章节切分为带面包屑的切片列表。
     */
    public List<SectionChunk> chunk(String docTitle, String markdownBody) {
        List<SectionChunk> result = new ArrayList<>();
        if (markdownBody == null || markdownBody.isBlank()) {
            return result;
        }

        String h1 = docTitle == null ? "" : docTitle.trim();
        String h2 = "";
        String h3 = "";
        StringBuilder sectionBuf = new StringBuilder();
        int seq = 0;

        String[] lines = markdownBody.replace("\r\n", "\n").split("\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("# ") && !trimmed.startsWith("## ")) {
                seq = flushSection(result, seq, buildBreadcrumb(h1, h2, h3), sectionBuf);
                h1 = trimmed.substring(2).trim();
                h2 = "";
                h3 = "";
            } else if (trimmed.startsWith("## ") && !trimmed.startsWith("### ")) {
                seq = flushSection(result, seq, buildBreadcrumb(h1, h2, h3), sectionBuf);
                h2 = trimmed.substring(3).trim();
                h3 = "";
            } else if (trimmed.startsWith("### ")) {
                seq = flushSection(result, seq, buildBreadcrumb(h1, h2, h3), sectionBuf);
                h3 = trimmed.substring(4).trim();
            } else {
                sectionBuf.append(line).append('\n');
            }
        }
        flushSection(result, seq, buildBreadcrumb(h1, h2, h3), sectionBuf);
        return result;
    }

    private int flushSection(List<SectionChunk> out, int seq, String breadcrumb, StringBuilder buf) {
        String text = buf.toString().trim();
        buf.setLength(0);
        if (text.isEmpty()) {
            return seq;
        }
        String headerPrefix = "【" + breadcrumb + "】\n";
        if (headerPrefix.length() + text.length() <= MAX_CHUNK_CHARS) {
            seq++;
            out.add(new SectionChunk(seq, breadcrumb, headerPrefix + text));
            return seq;
        }

        // 超长章节按双换行段落聚合，附带重叠尾部
        String[] paragraphs = text.split("\n{2,}");
        StringBuilder window = new StringBuilder();
        for (String para : paragraphs) {
            String p = para.trim();
            if (p.isEmpty()) {
                continue;
            }
            if (window.length() > 0 && headerPrefix.length() + window.length() + 2 + p.length() > MAX_CHUNK_CHARS) {
                String chunkBody = window.toString().trim();
                seq++;
                out.add(new SectionChunk(seq, breadcrumb, headerPrefix + chunkBody));
                String tail = chunkBody.length() > OVERLAP_CHARS
                        ? chunkBody.substring(chunkBody.length() - OVERLAP_CHARS)
                        : chunkBody;
                window.setLength(0);
                window.append(tail).append("\n\n");
            }
            if (window.length() > 0 && !window.toString().endsWith("\n\n")) {
                window.append("\n\n");
            }
            window.append(p);
        }
        if (window.length() > 0) {
            seq++;
            out.add(new SectionChunk(seq, breadcrumb, headerPrefix + window.toString().trim()));
        }
        return seq;
    }

    private String buildBreadcrumb(String h1, String h2, String h3) {
        List<String> parts = new ArrayList<>(3);
        if (h1 != null && !h1.isBlank()) {
            parts.add(h1);
        }
        if (h2 != null && !h2.isBlank() && !h2.equals(h1)) {
            parts.add(h2);
        }
        if (h3 != null && !h3.isBlank()) {
            parts.add(h3);
        }
        return parts.isEmpty() ? "未命名章节" : String.join(" > ", parts);
    }
}
