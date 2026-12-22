package com.example.textbook.entity;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class RecycleItem {
    private Long id;
    private Long textbookId;
    private String isbn;
    private String title;
    private String edition;
    private int quantity;
    private BigDecimal recyclePrice;
    private int accepted;
    private int wrongEdition;
    private int pirated;
    private int damaged;

    public static RecycleItem from(Textbook book, int quantity) {
        RecycleItem line = new RecycleItem();
        line.setTextbookId(book.getId());
        line.setTitle(book.getTitle());
        line.setIsbn(book.getIsbn());
        line.setEdition(book.getEdition());
        line.setRecyclePrice(book.getRecyclePrice());
        line.setQuantity(quantity);
        return line;
    }
}
