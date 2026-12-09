package vn.edu.nptbrowser.util;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Converts the omnibox input into an HTTP(S) URL or a UTF-8 web-search URL. */
public final class NavigationInput {
    private static final String SEARCH_ENDPOINT = "https://www.google.com/search?q=";
    private static final Pattern SCHEME_PATTERN = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*://.*$", Pattern.DOTALL);
    private static final Pattern IPV4_AUTHORITY = Pattern.compile("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})(?::(\\d{1,5}))?$");
    private static final Pattern IPV6_AUTHORITY = Pattern.compile("^\\[[0-9a-fA-F:]+\\](?::(\\d{1,5}))?$");
    private static final Pattern SINGLE_HOST_WITH_PORT = Pattern.compile("^[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]{0,61}[\\p{L}\\p{N}])?:(\\d{1,5})$");
    private static final Pattern DOMAIN_LABEL = Pattern.compile("^[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]{0,61}[\\p{L}\\p{N}])?$");
    private static final Pattern VALID_TLD = Pattern.compile("^(?:\\p{L}{2,63}|xn--[a-zA-Z0-9-]{2,59})$");

    private NavigationInput() {
    }

    public static String resolve(String input) {
        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException("Hãy nhập địa chỉ web hoặc từ khóa cần tìm.");
        }

        String candidate = input.trim();
        if (SCHEME_PATTERN.matcher(candidate).matches()) {
            return NetworkUtils.normalizeHttpUrl(candidate);
        }

        String authority = candidate.split("[/?#]", 2)[0];
        if (looksLikeAddressAuthority(authority)) {
            // Behave like a modern browser: prefer HTTPS for public domains, but use HTTP
            // for IPs, localhost, intranet hosts and explicit non-443 ports.
            if (isHttpFirstAuthority(authority)) {
                return NetworkUtils.normalizeHttpUrl("http://" + candidate);
            }
            return NetworkUtils.normalizeHttpUrl("https://" + candidate);
        }

        // URLEncoder applies UTF-8 and safely escapes +, &, #, %, emoji and Vietnamese accents.
        String encoded = URLEncoder.encode(candidate, StandardCharsets.UTF_8);
        return SEARCH_ENDPOINT + encoded;
    }

    private static boolean looksLikeAddressAuthority(String authority) {
        if (authority == null || authority.isBlank()) {
            return false;
        }
        for (int i = 0; i < authority.length(); i++) {
            if (Character.isWhitespace(authority.charAt(i))) {
                return false;
            }
        }
        String lower = authority.toLowerCase(Locale.ROOT);
        if (lower.equals("localhost")) {
            return true;
        }
        Matcher singleHostPort = SINGLE_HOST_WITH_PORT.matcher(authority);
        if (singleHostPort.matches()) {
            return isValidPort(singleHostPort.group(1));
        }
        if (isValidIpv4Authority(authority) || isValidIpv6Authority(authority)) {
            return true;
        }
        return isValidDomainAuthority(authority);
    }

    private static boolean isValidIpv4Authority(String authority) {
        Matcher matcher = IPV4_AUTHORITY.matcher(authority);
        if (!matcher.matches()) {
            return false;
        }
        for (int i = 1; i <= 4; i++) {
            int octet = Integer.parseInt(matcher.group(i));
            if (octet < 0 || octet > 255) {
                return false;
            }
        }
        String port = matcher.group(5);
        return port == null || isValidPort(port);
    }

    private static boolean isValidIpv6Authority(String authority) {
        Matcher matcher = IPV6_AUTHORITY.matcher(authority);
        if (!matcher.matches()) {
            return false;
        }
        String port = matcher.group(1);
        return port == null || isValidPort(port);
    }

    private static boolean isValidDomainAuthority(String authority) {
        String host = authority;
        int colon = authority.lastIndexOf(':');
        if (colon > 0) {
            String portPart = authority.substring(colon + 1);
            if (!isValidPort(portPart)) {
                return false;
            }
            host = authority.substring(0, colon);
        }
        if (host.length() > 253 || !host.contains(".")) {
            return false;
        }
        String[] labels = host.split("\\.", -1);
        if (labels.length < 2) {
            return false;
        }
        for (String label : labels) {
            if (label.isEmpty() || label.length() > 63 || !DOMAIN_LABEL.matcher(label).matches()) {
                return false;
            }
        }
        String tld = labels[labels.length - 1];
        return VALID_TLD.matcher(tld).matches();
    }

    private static boolean isValidPort(String portText) {
        if (portText == null || !portText.matches("\\d{1,5}")) {
            return false;
        }
        int port = Integer.parseInt(portText);
        return port >= 1 && port <= 65535;
    }

    private static boolean isHttpFirstAuthority(String authority) {
        String lower = authority.toLowerCase(Locale.ROOT);
        if (lower.equals("localhost") || lower.startsWith("localhost:")) {
            return true;
        }
        if (isValidIpv4Authority(lower) || isValidIpv6Authority(lower)) {
            return !lower.endsWith(":443");
        }
        if (SINGLE_HOST_WITH_PORT.matcher(lower).matches()) {
            return !lower.endsWith(":443");
        }
        if (lower.matches(".*:\\d{1,5}$")) {
            return !lower.endsWith(":443");
        }
        return lower.endsWith(".local") || lower.endsWith(".lan")
                || lower.endsWith(".internal") || lower.endsWith(".test")
                || lower.endsWith(".home.arpa") || lower.endsWith(".localdomain");
    }
}
