package com.example.textbook.common;

public record PageResult<T>(long total, java.util.List<T> list) {
}