package com.ordercenter.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

/**
 * 前端与后端分开部署时使用 CORS。
 * 不能使用 "*" 配合 allowCredentials，必须配置明确的前端域名。
 */
@Configuration
public class CorsConfig {

    // 本地开发调试允许的来源模式，WebSocket 握手复用
    public static final List<String> DEV_ORIGIN_PATTERNS = List.of(
            "http://localhost:*",
            "http://127.0.0.1:*",
            "http://10.*.*.*:5173",
            "http://192.168.*.*:5173",
            "http://172.16.*.*:5173",
            "http://172.17.*.*:5173",
            "http://172.18.*.*:5173",
            "http://172.19.*.*:5173",
            "http://172.20.*.*:5173",
            "http://172.21.*.*:5173",
            "http://172.22.*.*:5173",
            "http://172.23.*.*:5173",
            "http://172.24.*.*:5173",
            "http://172.25.*.*:5173",
            "http://172.26.*.*:5173",
            "http://172.27.*.*:5173",
            "http://172.28.*.*:5173",
            "http://172.29.*.*:5173",
            "http://172.30.*.*:5173",
            "http://172.31.*.*:5173"
    );

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") String allowedOrigins
    ) {
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isBlank())
                .toList();

        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(origins);
        // 本地局域网调试：允许 Vite 通过 192.168.x.x / 10.x.x.x / 172.16-31.x.x 访问
        configuration.setAllowedOriginPatterns(DEV_ORIGIN_PATTERNS);
        configuration.setAllowedMethods(List.of(
                "GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"
        ));
        configuration.setAllowedHeaders(List.of(
                "Authorization",
                "Content-Type",
                "X-Requested-With"
        ));
        // Excel 下载需要前端读取该响应头获取文件名
        configuration.setExposedHeaders(List.of("Content-Disposition"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }
}
