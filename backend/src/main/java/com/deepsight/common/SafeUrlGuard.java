package com.deepsight.common;

import java.net.InetAddress;
import java.net.URI;

/**
 * 外部网页抓取安全校验工具（防御 SSRF 服务端请求伪造）：
 * 仅允许 http/https 协议，并在建立连接前解析主机全部 IP，严格拦截回环、内网私网、链路本地及云元数据地址（如 169.254.169.254）。
 */
public final class SafeUrlGuard {

    private SafeUrlGuard() {
    }

    /**
     * 校验目标 URL 是否安全可访问，不安全时直接抛出 BizException。
     */
    public static URI validateExternalUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "目标 URL 不能为空");
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (Exception ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "目标 URL 格式非法");
        }

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅允许抓取 http 或 https 协议的公开网页");
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "目标 URL 缺少主机名");
        }
        String lowerHost = host.toLowerCase();
        if ("localhost".equals(lowerHost) || lowerHost.endsWith(".local") || lowerHost.endsWith(".internal")) {
            throw new BizException(ErrorCode.FORBIDDEN, "安全策略已拦截对本地或内部域名的访问");
        }

        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (Exception ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "无法解析目标域名: " + host);
        }

        for (InetAddress addr : addresses) {
            if (isForbiddenAddress(addr)) {
                throw new BizException(ErrorCode.FORBIDDEN, "安全策略已拦截对内网或云元数据地址的访问");
            }
        }
        return uri;
    }

    /**
     * 判断解析出的 IP 地址是否属于禁止访问的敏感网段。
     */
    public static boolean isForbiddenAddress(InetAddress addr) {
        if (addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] raw = addr.getAddress();
        // 额外拦截 CGNAT 100.64.0.0/10 与云厂商元数据 100.100.100.200（阿里云元数据 IP）
        if (raw.length == 4) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            if (b0 == 100 && (b1 >= 64 && b1 <= 127)) {
                return true;
            }
            if (b0 == 169 && b1 == 254) {
                return true;
            }
            if (b0 == 0 || b0 >= 224) {
                return true;
            }
        } else if (raw.length == 16) {
            // 拦截 IPv6 ULA fc00::/7
            int first = raw[0] & 0xFE;
            if (first == 0xFC) {
                return true;
            }
        }
        return false;
    }
}
