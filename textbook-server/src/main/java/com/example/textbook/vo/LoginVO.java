package com.example.textbook.vo;

public record LoginVO(String token, Long id, String username, String realName, String role) {
}