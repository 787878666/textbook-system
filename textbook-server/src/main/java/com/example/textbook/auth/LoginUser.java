package com.example.textbook.auth;

/**
 * 登录态：只放 JWT 里携带的最小信息。
 */
public record LoginUser(Long id, String role) {
}