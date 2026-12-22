package com.deepsight.common;

import jakarta.servlet.http.HttpServletRequest;

import java.math.BigInteger;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;

/**
 * 客户端 IP 安全提取与 IPv6 网段归并工具类。
 * 说明：仅当直连对端地址命中可信反向代理网段时才读取 Nginx 写入的 X-Real-IP，
 * 严禁无条件采信客户端可伪造的 X-Forwarded-For，避免攻击者伪造请求头绕过配额与防爆破限制。
 */
public final class IpUtils {

    private IpUtils() {
    }

    /**
     * 提取真实客户端 IP。
     */
    public static String extractClientIp(HttpServletRequest request, List<String> trustedProxies) {
        String remoteAddr = normalizeLiteral(request.getRemoteAddr());
        if (isTrustedProxy(remoteAddr, trustedProxies)) {
            String realIp = request.getHeader("X-Real-IP");
            if (realIp != null && !realIp.isBlank()) {
                return normalizeLiteral(realIp.trim());
            }
        }
        return remoteAddr;
    }

    /**
     * 将客户端 IP 转换为配额统计 Key：IPv4 保持原样，IPv6 按指定前缀长度（如 /64）截断归并。
     */
    public static String toQuotaIpKey(String clientIp, int ipv6PrefixLength) {
        if (clientIp == null || clientIp.isBlank()) {
            return "unknown";
        }
        try {
            InetAddress addr = InetAddress.getByName(clientIp);
            if (addr instanceof Inet6Address) {
                int prefix = Math.max(16, Math.min(128, ipv6PrefixLength));
                byte[] bytes = addr.getAddress();
                int fullBytes = prefix / 8;
                int remainBits = prefix % 8;
                for (int i = fullBytes; i < bytes.length; i++) {
                    if (i == fullBytes && remainBits > 0) {
                        int mask = 0xFF << (8 - remainBits);
                        bytes[i] = (byte) (bytes[i] & mask);
                    } else {
                        bytes[i] = 0;
                    }
                }
                InetAddress masked = InetAddress.getByAddress(bytes);
                return masked.getHostAddress() + "/" + prefix;
            }
            return addr.getHostAddress();
        } catch (UnknownHostException ex) {
            return clientIp;
        }
    }

    /**
     * 判断直连地址是否属于可信代理（支持精确 IP 或 CIDR，如 172.16.0.0/12）。
     */
    public static boolean isTrustedProxy(String remoteAddr, List<String> trustedProxies) {
        if (remoteAddr == null || trustedProxies == null || trustedProxies.isEmpty()) {
            return false;
        }
        for (String rule : trustedProxies) {
            if (rule == null || rule.isBlank()) {
                continue;
            }
            String trimmed = rule.trim();
            if (!trimmed.contains("/")) {
                if (sameAddress(remoteAddr, trimmed)) {
                    return true;
                }
            } else if (matchesCidr(remoteAddr, trimmed)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameAddress(String ip1, String ip2) {
        try {
            return InetAddress.getByName(ip1).equals(InetAddress.getByName(ip2));
        } catch (UnknownHostException ex) {
            return ip1.equals(ip2);
        }
    }

    private static boolean matchesCidr(String ip, String cidr) {
        try {
            String[] parts = cidr.split("/", 2);
            InetAddress ipAddr = InetAddress.getByName(ip);
            InetAddress netAddr = InetAddress.getByName(parts[0]);
            byte[] ipBytes = ipAddr.getAddress();
            byte[] netBytes = netAddr.getAddress();
            if (ipBytes.length != netBytes.length) {
                return false;
            }
            int prefixLen = Integer.parseInt(parts[1]);
            int totalBits = ipBytes.length * 8;
            BigInteger ipVal = new BigInteger(1, ipBytes);
            BigInteger netVal = new BigInteger(1, netBytes);
            BigInteger mask = prefixLen == 0
                    ? BigInteger.ZERO
                    : BigInteger.ONE.shiftLeft(totalBits).subtract(BigInteger.ONE)
                    .shiftRight(totalBits - prefixLen).shiftLeft(totalBits - prefixLen);
            return ipVal.and(mask).equals(netVal.and(mask));
        } catch (Exception ex) {
            return false;
        }
    }

    private static String normalizeLiteral(String ip) {
        if (ip == null) {
            return "unknown";
        }
        if ("0:0:0:0:0:0:0:1".equals(ip)) {
            return "127.0.0.1";
        }
        return ip;
    }
}
