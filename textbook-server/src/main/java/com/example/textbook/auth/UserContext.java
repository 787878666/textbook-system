package com.example.textbook.auth;

import com.example.textbook.common.BizException;

/**
 * 当前请求的登录用户，由 LoginInterceptor 写入，请求结束后清理。
 */
public final class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(LoginUser user) {
        HOLDER.set(user);
    }

    public static LoginUser get() {
        LoginUser user = HOLDER.get();
        if (user == null) {
            throw new BizException(401, "未登录或登录已过期");
        }
        return user;
    }

    public static Long getUserId() {
        return get().id();
    }

    public static String getRole() {
        return get().role();
    }

    public static void clear() {
        HOLDER.remove();
    }
}