package com.example.textbook.entity;

import lombok.Data;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Data
public class Textbook {
    private Long id;
    private String isbn;
    private String title;
    private String author;
    private String publisher;
    private String edition;
    private BigDecimal price;
    private int status;
    private int newStock;
    private int newLockedStock;
    private int usedStock;
    private int usedLockedStock;

    public int getNewAvailable() { return newStock - newLockedStock; }
    public int getUsedAvailable() { return usedStock - usedLockedStock; }
    public BigDecimal getRecyclePrice() {
        return price.multiply(new BigDecimal("0.5")).setScale(2, RoundingMode.HALF_UP);
    }
}
