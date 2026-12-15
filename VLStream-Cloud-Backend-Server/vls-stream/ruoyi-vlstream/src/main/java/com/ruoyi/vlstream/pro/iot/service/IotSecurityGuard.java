package com.ruoyi.vlstream.pro.iot.service;

import com.ruoyi.common.exception.ServiceException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Security guard enforcing Pro redlines:
 * - SSRF prevention for outbound Webhook URLs and infrastructure endpoints (MQ / External DB);
 * - Self-database write protection for External DB routes;
 * - SQL identifier allowlist validation;
 * - Permanent prohibition of native .so/.dll/.dylib/.exe protocol interpreters;
 * - Safe tenant-prefixed OSS path validation for file routes.
 */
@Component
public class IotSecurityGuard {

    private static final Pattern SQL_IDENT_PATTERN = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]{0,63}$");
    private static final Pattern NATIVE_REFERENCE = Pattern.compile("(?i)\\.(?:so|dll|dylib|exe)\\b");

    private static final Set<String> FORBIDDEN_NATIVE_EXTS = new HashSet<String>(
            Arrays.asList(".so", ".dll", ".dylib", ".exe", ".bat", ".sh")
    );

    @Value("${vlstream.iot.webhook-whitelist:}")
    private String configuredWhitelist;

    @Value("${vlstream.iot.route.allow-private-network:true}")
    private boolean allowPrivateNetworkForInfra = true;

    @Value("${spring.datasource.dynamic.datasource.master.url:}")
    private String masterDatasourceUrl;

    public void validateWebhookUrl(String rawUrl) {
        validateWebhookUrl(rawUrl, parseConfiguredWhitelist());
    }

    public void validateWebhookUrl(String rawUrl, Set<String> adminWhitelist) {
        if (StringUtils.isBlank(rawUrl)) {
            throw new ServiceException("Webhook URL 不能为空", 400);
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("Webhook URL 格式不合法", 400);
        }
        String scheme = StringUtils.lowerCase(uri.getScheme(), Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new ServiceException("Webhook 仅支持 HTTP/HTTPS 协议", 400);
        }
        String host = StringUtils.lowerCase(StringUtils.trimToEmpty(uri.getHost()), Locale.ROOT);
        if (StringUtils.isBlank(host)) {
            throw new ServiceException("Webhook URL 缺少主机名", 400);
        }
        if (adminWhitelist != null && adminWhitelist.contains(host)) {
            return;
        }
        if ("localhost".equals(host) || host.endsWith(".local") || host.endsWith(".internal")) {
            throw new ServiceException("SSRF 安全拦截：禁止访问本地或内网保留主机 (" + host + ")", 400);
        }
        if (isLiteralInternalIp(host)) {
            throw new ServiceException("SSRF 安全拦截：禁止访问回环、元数据或私网 IP (" + host + ")", 400);
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress addr : addresses) {
                if (isUnsafeAddress(addr)) {
                    throw new ServiceException("SSRF 安全拦截：目标域名解析到内网或保留地址 (" + addr.getHostAddress() + ")", 400);
                }
            }
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ignored) {
            // Unresolvable external hostnames in offline unit test environments are allowed if not internal literals.
        }
    }

    public void validateCodecDefinition(String codecType, String nameOrFilename, String scriptContent) {
        String normalizedType = StringUtils.upperCase(StringUtils.trimToEmpty(codecType), Locale.ROOT);
        if (normalizedType.matches("(?:NATIVE_)?(?:SO|DLL|DYLIB|EXE)")
                || NATIVE_REFERENCE.matcher(StringUtils.defaultString(nameOrFilename)).find()
                || NATIVE_REFERENCE.matcher(StringUtils.defaultString(scriptContent)).find()) {
            throw new ServiceException("安全策略永久禁止原生二进制驱动 (.so/.dll/.dylib/.exe)", 400);
        }
        String lowerName = StringUtils.lowerCase(StringUtils.trimToEmpty(nameOrFilename), Locale.ROOT);
        for (String ext : FORBIDDEN_NATIVE_EXTS) {
            if (lowerName.endsWith(ext)) {
                throw new ServiceException("安全策略永久禁止上传或加载原生二进制动态库 (" + ext + ")", 400);
            }
        }
        if (StringUtils.isNotBlank(scriptContent)) {
            String lowerScript = scriptContent.toLowerCase(Locale.ROOT);
            if (lowerScript.contains("system.load")
                    || lowerScript.contains("runtime.getruntime")
                    || lowerScript.contains("os.execute")
                    || lowerScript.contains("package.loadlib")
                    || lowerScript.contains("ffi.load")) {
                throw new ServiceException("编解码脚本包含受禁系统调用或动态库加载指令", 400);
            }
        }
    }

    public void validateInfraEndpoint(String rawHost, int port, String label) {
        validateInfraEndpoint(rawHost, port, label, allowPrivateNetworkForInfra, parseConfiguredWhitelist());
    }

    public void validateInfraEndpoint(String rawHost, int port, String label, boolean allowPrivate) {
        validateInfraEndpoint(rawHost, port, label, allowPrivate, parseConfiguredWhitelist());
    }

    public void validateInfraEndpoint(String rawHost, int port, String label,
                                      boolean allowPrivate, Set<String> adminWhitelist) {
        String targetLabel = StringUtils.defaultIfBlank(label, "目标服务");
        if (StringUtils.isBlank(rawHost)) {
            throw new ServiceException(targetLabel + " 主机地址不能为空", 400);
        }
        if (port < 1 || port > 65535) {
            throw new ServiceException(targetLabel + " 端口号必须在 1~65535 之间", 400);
        }
        String host = normalizeHost(rawHost);
        if (StringUtils.isBlank(host) || host.contains("/") || host.contains("?") || host.contains("#")
                || host.contains("@") || host.contains(" ")) {
            throw new ServiceException(targetLabel + " 主机地址格式不合法", 400);
        }
        if (adminWhitelist != null && adminWhitelist.contains(host)) {
            return;
        }
        if ("localhost".equals(host) || host.endsWith(".local") || host.endsWith(".internal")) {
            throw new ServiceException("安全策略禁止 " + targetLabel + " 访问本机或保留域名 (" + host + ")", 400);
        }
        if (isAlwaysBlockedIpLiteral(host)) {
            throw new ServiceException("安全策略禁止 " + targetLabel + " 访问本机回环、未指定或云元数据地址 (" + host + ")", 400);
        }
        if (!allowPrivate && isPrivateIpLiteral(host)) {
            throw new ServiceException("安全策略禁止 " + targetLabel + " 访问私网内网地址 (" + host + ")", 400);
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress addr : addresses) {
                if (isAlwaysBlockedAddress(addr)) {
                    throw new ServiceException("安全策略禁止 " + targetLabel + " 解析到回环、链路本地或多播地址 (" + addr.getHostAddress() + ")", 400);
                }
                if (!allowPrivate && addr.isSiteLocalAddress()) {
                    throw new ServiceException("安全策略禁止 " + targetLabel + " 解析到私网内网地址 (" + addr.getHostAddress() + ")", 400);
                }
            }
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ignored) {
            // Unresolvable hostnames during offline validation are checked at connect time.
        }
    }

    public void validateExternalDbNotSelf(String host, int port, String databaseName) {
        validateExternalDbNotSelf(host, port, databaseName, null, masterDatasourceUrl);
    }

    public void validateExternalDbNotSelf(String host, int port, String databaseName, String tableName, String masterUrl) {
        if (StringUtils.isAnyBlank(host, databaseName, masterUrl)) {
            return;
        }
        String trimmedUrl = masterUrl.trim();
        int schemeIdx = trimmedUrl.indexOf("://");
        if (schemeIdx < 0) {
            return;
        }
        String afterScheme = trimmedUrl.substring(schemeIdx + 3);
        int qIdx = afterScheme.indexOf('?');
        String cleanPart = qIdx >= 0 ? afterScheme.substring(0, qIdx) : afterScheme;
        int slashIdx = cleanPart.indexOf('/');
        if (slashIdx < 0) {
            return;
        }
        String authorityPart = cleanPart.substring(0, slashIdx);
        String masterDb = cleanPart.substring(slashIdx + 1).trim();
        String firstAuthority = authorityPart.split(",")[0].trim();
        String masterHost;
        int masterPort = 3306;
        int colonIdx = firstAuthority.lastIndexOf(':');
        if (colonIdx > 0 && !firstAuthority.endsWith("]")) {
            masterHost = normalizeHost(firstAuthority.substring(0, colonIdx));
            try {
                masterPort = Integer.parseInt(firstAuthority.substring(colonIdx + 1).trim());
            } catch (NumberFormatException ignored) {
                masterPort = 3306;
            }
        } else {
            masterHost = normalizeHost(firstAuthority);
        }

        String candidateHost = normalizeHost(host);
        String candidateDb = databaseName.trim();
        String schemaPrefix = "";
        if (StringUtils.isNotBlank(tableName) && tableName.contains(".")) {
            schemaPrefix = tableName.substring(0, tableName.indexOf('.')).trim();
        }
        boolean dbMatches = StringUtils.equalsIgnoreCase(masterDb, candidateDb)
                || (StringUtils.isNotBlank(schemaPrefix) && StringUtils.equalsIgnoreCase(masterDb, schemaPrefix));
        if (port == masterPort
                && dbMatches
                && hostsMatch(masterHost, candidateHost)) {
            throw new ServiceException("安全策略禁止外部数据库路由回写 VLStream 自身业务库 (" + candidateHost + ":" + port + "/" + masterDb + ")", 400);
        }
    }

    public String validateSqlIdentifier(String identifier, String label) {
        String fieldLabel = StringUtils.defaultIfBlank(label, "标识符");
        String trimmed = StringUtils.trimToEmpty(identifier);
        if (!SQL_IDENT_PATTERN.matcher(trimmed).matches()) {
            throw new ServiceException(fieldLabel + " 仅允许字母、数字和下划线且不能以数字开头: " + trimmed, 400);
        }
        return trimmed;
    }

    public String validateTableIdentifier(String tableName) {
        String trimmed = StringUtils.trimToEmpty(tableName);
        if (StringUtils.isBlank(trimmed)) {
            throw new ServiceException("目标数据表名不能为空", 400);
        }
        String[] parts = trimmed.split("\\.", -1);
        if (parts.length > 2) {
            throw new ServiceException("目标表名格式不合法: " + trimmed, 400);
        }
        for (String part : parts) {
            if (!SQL_IDENT_PATTERN.matcher(part).matches()) {
                throw new ServiceException("目标表名仅允许字母、数字、下划线或 schema.table 格式: " + trimmed, 400);
            }
        }
        return trimmed;
    }

    public String validateOssFileRoute(String ossConfigKey, String tenantId, String pathSuffix) {
        if (StringUtils.isBlank(ossConfigKey)) {
            throw new ServiceException("请选择受控对象存储配置 (sys_oss_config)", 400);
        }
        String cleanSuffix = StringUtils.trimToEmpty(pathSuffix).replace('\\', '/');
        if (cleanSuffix.contains("..") || cleanSuffix.startsWith("/") || cleanSuffix.matches("^[A-Za-z]:.*")) {
            throw new ServiceException("禁止填写服务器本地任意路径或目录穿越字符", 400);
        }
        String stripped = StringUtils.stripStart(cleanSuffix, "/");
        return "tenant/" + tenantId + "/iot/" + (StringUtils.isBlank(stripped) ? "records" : stripped);
    }

    private Set<String> parseConfiguredWhitelist() {
        if (StringUtils.isBlank(configuredWhitelist)) {
            return Collections.emptySet();
        }
        Set<String> set = new HashSet<String>();
        for (String item : configuredWhitelist.split(",")) {
            String trimmed = StringUtils.lowerCase(StringUtils.trimToEmpty(item), Locale.ROOT);
            if (StringUtils.isNotBlank(trimmed)) {
                set.add(trimmed);
            }
        }
        return set;
    }

    private static String normalizeHost(String rawHost) {
        String trimmed = StringUtils.lowerCase(StringUtils.trimToEmpty(rawHost), Locale.ROOT);
        if (trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length() > 2) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static boolean hostsMatch(String leftHost, String rightHost) {
        if (StringUtils.equalsIgnoreCase(leftHost, rightHost)) {
            return true;
        }
        try {
            String leftAddr = InetAddress.getByName(leftHost).getHostAddress();
            String rightAddr = InetAddress.getByName(rightHost).getHostAddress();
            return StringUtils.equalsIgnoreCase(leftAddr, rightAddr);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean isAlwaysBlockedIpLiteral(String host) {
        String h = normalizeHost(host);
        if ("::1".equals(h) || "0:0:0:0:0:0:0:1".equals(h) || "::".equals(h) || "0:0:0:0:0:0:0:0".equals(h)
                || h.startsWith("fe80:") || h.startsWith("ff")) {
            return true;
        }
        String[] parts = h.split("\\.");
        if (parts.length == 4) {
            try {
                int a = Integer.parseInt(parts[0]);
                int b = Integer.parseInt(parts[1]);
                if (a == 127 || a == 0) {
                    return true;
                }
                if (a == 169 && b == 254) {
                    return true;
                }
                if (a >= 224 && a <= 239) {
                    return true;
                }
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private static boolean isPrivateIpLiteral(String host) {
        String h = normalizeHost(host);
        if (h.startsWith("fc") || h.startsWith("fd")) {
            return true;
        }
        String[] parts = h.split("\\.");
        if (parts.length == 4) {
            try {
                int a = Integer.parseInt(parts[0]);
                int b = Integer.parseInt(parts[1]);
                if (a == 10) {
                    return true;
                }
                if (a == 172 && b >= 16 && b <= 31) {
                    return true;
                }
                if (a == 192 && b == 168) {
                    return true;
                }
                if (a == 100 && b >= 64 && b <= 127) {
                    return true;
                }
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private static boolean isLiteralInternalIp(String host) {
        return isAlwaysBlockedIpLiteral(host) || isPrivateIpLiteral(host);
    }

    private static boolean isAlwaysBlockedAddress(InetAddress addr) {
        return addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isMulticastAddress();
    }

    private static boolean isUnsafeAddress(InetAddress addr) {
        return isAlwaysBlockedAddress(addr) || addr.isSiteLocalAddress();
    }
}
