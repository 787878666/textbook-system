package com.example.textbook.auth;

import com.example.textbook.common.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;

@Component
@RequiredArgsConstructor
public class LoginInterceptor implements HandlerInterceptor {

    private static final String BEARER = "Bearer ";

    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 跨域预检直接放行
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        // 只拦截 Controller 方法（静态资源等直接放行）
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }

        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            return reject(response, 401, "未登录或登录已过期");
        }
        String token = header.substring(BEARER.length()).trim();
        LoginUser user = jwtUtil.parseToken(token);
        if (user == null) {
            return reject(response, 401, "未登录或登录已过期");
        }

        String path = request.getRequestURI();
        String role = user.role();
        if (path.startsWith("/api/admin/")
                && !"/api/admin/classes/options".equals(path)
                && !"ADMIN".equals(role)) {
            return reject(response, 403, "无权限访问");
        }
        if (path.startsWith("/api/teacher/") && !"TEACHER".equals(role)) {
            return reject(response, 403, "无权限访问");
        }
        if (path.startsWith("/api/student/") && !"STUDENT".equals(role)) {
            return reject(response, 403, "无权限访问");
        }

        UserContext.set(user);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }

    private boolean reject(HttpServletResponse response, int code, String msg) throws Exception {
        response.setStatus(code);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(Result.fail(code, msg)));
        return false;
    }
}