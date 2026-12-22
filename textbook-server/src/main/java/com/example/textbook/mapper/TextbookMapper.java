package com.example.textbook.mapper;

import com.example.textbook.entity.Textbook;
import org.apache.ibatis.annotations.*;
import java.util.List;

public interface TextbookMapper {
    String FILTER = """
        FROM textbook WHERE 1=1
        <if test="status != null">AND status=#{status}</if>
        <if test="keyword != null and keyword != ''">
          AND (title LIKE CONCAT('%',#{keyword},'%') OR isbn LIKE CONCAT('%',#{keyword},'%')
           OR author LIKE CONCAT('%',#{keyword},'%') OR publisher LIKE CONCAT('%',#{keyword},'%'))
        </if>
        """;

    @Select("<script>SELECT COUNT(*) " + FILTER + "</script>")
    long count(String keyword, Integer status);

    @Select("<script>SELECT * " + FILTER + " ORDER BY id DESC LIMIT #{offset},#{size}</script>")
    List<Textbook> page(String keyword, Integer status, long offset, int size);

    record Stats(long total, long active, long newAvailable, long usedAvailable) {}

    @Select("""
        SELECT COUNT(*), COALESCE(SUM(status=1),0),
               COALESCE(SUM(new_stock-new_locked_stock),0),
               COALESCE(SUM(used_stock-used_locked_stock),0) FROM textbook
        """)
    Stats stats();

    @Select("SELECT * FROM textbook WHERE id=#{id}")
    Textbook find(Long id);

    @Select("SELECT * FROM textbook WHERE id=#{id} FOR UPDATE")
    Textbook lock(Long id);

    @Insert("""
        INSERT INTO textbook(isbn,title,author,publisher,edition,price)
        VALUES(#{isbn},#{title},#{author},#{publisher},#{edition},#{price})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Textbook book);

    @Update("""
        UPDATE textbook SET title=#{title},author=#{author},publisher=#{publisher},
          edition=#{edition},price=#{price} WHERE id=#{id}
        """)
    int update(Textbook book);

    @Update("UPDATE textbook SET status=#{status} WHERE id=#{id}")
    int changeStatus(Long id, int status);

    @Update("UPDATE textbook SET new_stock=new_stock+#{quantity} WHERE id=#{id}")
    int addNew(Long id, int quantity);

    @Update("UPDATE textbook SET used_stock=used_stock+#{quantity} WHERE id=#{id}")
    int addUsed(Long id, int quantity);
}
