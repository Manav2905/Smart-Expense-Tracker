package com.expensetracker.service;

import com.expensetracker.util.AppConfig;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

/**
 * Minimal Google OAuth 2.0 helper (authorization code flow).
 */
public class GoogleOAuthService {

    private static final String AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token";
    private static final String USERINFO_ENDPOINT = "https://openidconnect.googleapis.com/v1/userinfo";

    private static final SecureRandom RNG = new SecureRandom();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    private final String clientId;
    private final String clientSecret;

    public GoogleOAuthService() {
        this.clientId = AppConfig.get("google.oauth.clientId", "");
        this.clientSecret = AppConfig.get("google.oauth.clientSecret", "");
    }

    public boolean isEnabled() {
        return !clientId.isBlank() && !clientSecret.isBlank();
    }

    public String newState() {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    public String buildAuthorizationUrl(String redirectUri, String state) {
        return AUTH_ENDPOINT
                + "?client_id=" + enc(clientId)
                + "&redirect_uri=" + enc(redirectUri)
                + "&response_type=code"
                + "&scope=" + enc("openid email profile")
                + "&state=" + enc(state)
                + "&access_type=online"
                + "&include_granted_scopes=true"
                + "&prompt=select_account";
    }

    public GoogleProfile exchangeCode(String code, String redirectUri)
            throws IOException, InterruptedException {
        String body = "code=" + enc(code)
                + "&client_id=" + enc(clientId)
                + "&client_secret=" + enc(clientSecret)
                + "&redirect_uri=" + enc(redirectUri)
                + "&grant_type=authorization_code";

        HttpRequest tokenReq = HttpRequest.newBuilder(URI.create(TOKEN_ENDPOINT))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .timeout(Duration.ofSeconds(15))
                .build();

        HttpResponse<String> tokenResp = http.send(tokenReq, HttpResponse.BodyHandlers.ofString());
        if (tokenResp.statusCode() < 200 || tokenResp.statusCode() >= 300) {
            throw new IOException("Google token exchange failed: HTTP " + tokenResp.statusCode());
        }

        String accessToken = extractJsonString(tokenResp.body(), "access_token");
        if (accessToken == null || accessToken.isBlank()) {
            throw new IOException("Google token response missing access_token");
        }

        HttpRequest profileReq = HttpRequest.newBuilder(URI.create(USERINFO_ENDPOINT))
                .header("Authorization", "Bearer " + accessToken)
                .header("Accept", "application/json")
                .GET()
                .timeout(Duration.ofSeconds(15))
                .build();

        HttpResponse<String> profileResp = http.send(profileReq, HttpResponse.BodyHandlers.ofString());
        if (profileResp.statusCode() < 200 || profileResp.statusCode() >= 300) {
            throw new IOException("Google userinfo failed: HTTP " + profileResp.statusCode());
        }

        String email = extractJsonString(profileResp.body(), "email");
        String name = extractJsonString(profileResp.body(), "name");
        String sub = extractJsonString(profileResp.body(), "sub");
        boolean verified = extractJsonBoolean(profileResp.body(), "email_verified");

        if (email == null || email.isBlank()) {
            throw new IOException("Google userinfo missing email");
        }
        if (!verified) {
            throw new IOException("Google account email is not verified");
        }
        return new GoogleProfile(email, name == null ? "" : name, sub == null ? "" : sub);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    // Tiny key-value JSON readers for flat responses from Google APIs.
    private static String extractJsonString(String json, String key) {
        int k = json.indexOf('"' + key + '"');
        if (k < 0) return null;
        int colon = json.indexOf(':', k);
        if (colon < 0) return null;
        int firstQuote = json.indexOf('"', colon + 1);
        if (firstQuote < 0) return null;

        StringBuilder out = new StringBuilder();
        boolean escaped = false;
        for (int i = firstQuote + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escaped) {
                switch (c) {
                    case '"' -> out.append('"');
                    case '\\' -> out.append('\\');
                    case '/' -> out.append('/');
                    case 'b' -> out.append('\b');
                    case 'f' -> out.append('\f');
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case 'u' -> {
                        if (i + 4 >= json.length()) return out.toString();
                        out.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                        i += 4;
                    }
                    default -> out.append(c);
                }
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '"') {
                return out.toString();
            } else {
                out.append(c);
            }
        }
        return null;
    }

    private static boolean extractJsonBoolean(String json, String key) {
        int k = json.indexOf('"' + key + '"');
        if (k < 0) return false;
        int colon = json.indexOf(':', k);
        if (colon < 0) return false;
        String tail = json.substring(colon + 1).trim();
        return tail.startsWith("true");
    }

    public record GoogleProfile(String email, String name, String sub) {}
}
