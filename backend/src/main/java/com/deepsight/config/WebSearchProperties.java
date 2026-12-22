package com.deepsight.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 联网搜索与外部网页抓取配置属性（POJO）。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "deepsight.search")
public class WebSearchProperties {

    /** 搜索服务通道：auto（按已配置密钥自动选择，无密钥时降级公开搜索）/ bocha / tavily / public */
    private String provider = "auto";

    /** 博查（Bocha）联网搜索 API Key（可选，由环境变量 DEEPSIGHT_BOCHA_API_KEY 注入） */
    private String bochaApiKey = "";

    /** Tavily 联网搜索 API Key（可选，由环境变量 DEEPSIGHT_TAVILY_API_KEY 注入） */
    private String tavilyApiKey = "";

    /** 搜索与网页抓取单次 HTTP 请求超时（毫秒） */
    private int timeoutMs = 8000;
}
