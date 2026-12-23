package com.ordercenter.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WebSocket 握手端点的安全规则测试。
 * 只加载安全配置，接口用一个最简单的控制器代替，不启动数据库和 Redis。
 */
class WebSocketEndpointSecurityTest {

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(SecurityConfig.class, TestDependencies.class, StubEndpoints.class);
        context.refresh();

        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean(FilterChainProxy.class))
                .build();
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @Test
    @DisplayName("未登录时可以访问 WebSocket 握手端点，鉴权交给握手拦截器")
    void permitsWebSocketHandshakeWithoutAuthentication() throws Exception {
        // 浏览器发起握手时同样不带 Authorization 头
        mockMvc.perform(get("/ws/notifications").param("token", "any-token"))
                .andExpect(status().isOk())
                .andExpect(content().string("ws-endpoint"));
    }

    @Test
    @DisplayName("未登录时普通业务接口仍然返回 401")
    void keepsBusinessApiProtected() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized());
    }

    /**
     * 安全配置依赖的组件：未带 Authorization 头时 JWT 过滤器直接放行到后续过滤器。
     * 安全规则按 Spring MVC 的方式匹配路径，因此同时启用 MVC。
     */
    @EnableWebMvc
    @Configuration
    static class TestDependencies {

        @Bean
        JwtAuthenticationFilter jwtAuthenticationFilter() {
            return new JwtAuthenticationFilter(null, null, null);
        }

        @Bean
        RestAuthenticationEntryPoint authenticationEntryPoint() {
            return new RestAuthenticationEntryPoint(new ObjectMapper());
        }

        @Bean
        RestAccessDeniedHandler accessDeniedHandler() {
            return new RestAccessDeniedHandler(new ObjectMapper());
        }

        // 安全配置启用了 CORS，提供一个空的跨域配置即可
        @Bean
        CorsConfigurationSource corsConfigurationSource() {
            return request -> new CorsConfiguration();
        }
    }

    /**
     * 提供安全规则测试用到的两个路径。
     */
    @RestController
    static class StubEndpoints {

        @GetMapping("/ws/notifications")
        String websocketEndpoint() {
            return "ws-endpoint";
        }

        @GetMapping("/api/notifications")
        String businessEndpoint() {
            return "business-endpoint";
        }
    }
}
