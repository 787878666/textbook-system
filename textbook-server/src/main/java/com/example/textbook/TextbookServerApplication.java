package com.example.textbook;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@MapperScan("com.example.textbook.mapper")
public class TextbookServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(TextbookServerApplication.class, args);
    }
}