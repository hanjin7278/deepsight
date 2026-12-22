package com.deepsight.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 账号与客户端 IP 大模型调用额度控制配置属性（对应 deepsight.quota.*）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "deepsight.quota")
public class QuotaProperties {

    /** 是否启用调用额度限制，本地联调可按需关闭 */
    private boolean enabled = true;

    /** 单个体验账号每日默认可发起的调研会话次数 */
    private int userDailySessionLimit = 20;

    /** 单个体验账号每日默认可发起的报告追问次数 */
    private int userDailyChatLimit = 60;

    /** 单个体验账号每日默认可消耗的大模型调用总次数 */
    private int userDailyModelCallLimit = 400;

    /** 单个客户端 IP 每日可发起的调研会话次数（防止公共演示号被单人耗尽） */
    private int ipDailySessionLimit = 5;

    /** 单个客户端 IP 每日可发起的报告追问次数 */
    private int ipDailyChatLimit = 20;

    /** 单个客户端 IP 每日可消耗的大模型调用总次数 */
    private int ipDailyModelCallLimit = 120;

    /** 单次深度调研允许消耗的大模型调用次数上限，同时作为发起调研前的预留额度 */
    private int sessionModelCallCap = 20;

    /** 单次报告追问允许消耗的大模型调用次数上限，同时作为发起追问前的预留额度 */
    private int chatModelCallCap = 3;

    /** 全站每日最大 Token 熔断阈值，超过后暂停实时推理并引导体验回放 */
    private long globalDailyTokenLimit = 2_000_000L;

    /** IPv6 地址归并计数前缀长度（默认按 /64 网段合并，防止轮换后缀绕过限流） */
    private int ipv6PrefixLength = 64;

    /** 可信反向代理 IP 或 CIDR 列表（仅来自可信代理的连接才读取 X-Real-IP） */
    private List<String> trustedProxies = new ArrayList<>(List.of("127.0.0.1", "::1", "172.16.0.0/12"));
}
