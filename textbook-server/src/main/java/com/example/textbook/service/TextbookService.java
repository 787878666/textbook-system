package com.example.textbook.service;

import com.example.textbook.common.BizException;
import com.example.textbook.common.PageResult;
import com.example.textbook.dto.TextbookDTO;
import com.example.textbook.entity.Textbook;
import com.example.textbook.mapper.TextbookMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TextbookService {
    private final TextbookMapper books;

    public PageResult<Textbook> page(String keyword, Integer status, int page, int size) {
        String key = keyword == null ? "" : keyword.trim();
        int limit = Math.max(1, Math.min(size, 100));
        return new PageResult<>(books.count(key, status),
                books.page(key, status, (Math.max(1, page) - 1L) * limit, limit));
    }

    public TextbookMapper.Stats stats() { return books.stats(); }

    public Long save(Long id, TextbookDTO dto) {
        Textbook book = new Textbook();
        book.setId(id);
        book.setIsbn(dto.isbn().trim());
        book.setTitle(dto.title().trim());
        book.setAuthor(dto.author() == null ? null : dto.author().trim());
        book.setEdition(dto.edition() == null ? null : dto.edition().trim());
        book.setPublisher(dto.publisher().trim());
        book.setPrice(dto.price());
        if (id == null) {
            try {
                books.insert(book);
            } catch (DuplicateKeyException ex) {
                throw new BizException("ISBN 已存在，请检查是否为同一本教材");
            }
        } else {
            Textbook original = books.find(id);
            if (original == null) throw new BizException(404, "教材不存在");
            if (!original.getIsbn().equals(book.getIsbn())) throw new BizException("换 ISBN 请新增教材");
            books.update(book);
        }
        return book.getId();
    }

    public void changeStatus(Long id, int status) {
        if (books.find(id) == null) throw new BizException(404, "教材不存在");
        books.changeStatus(id, status);
    }
}
