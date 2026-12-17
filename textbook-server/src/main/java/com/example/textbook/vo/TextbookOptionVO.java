package com.example.textbook.vo;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class TextbookOptionVO {
    private Long id;
    private String isbn;
    private String title;
    private String author;
    private String publisher;
    private String edition;
    private BigDecimal price;
}
