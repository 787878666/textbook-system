package com.example.textbook.mapper;

import com.example.textbook.entity.SelectionReview;
import com.example.textbook.vo.ReviewVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface SelectionReviewMapper {

    @Insert("""
            INSERT INTO selection_review (selection_id, reviewer_id, result, comment)
            VALUES (#{selectionId}, #{reviewerId}, #{result}, #{comment})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(SelectionReview review);

    @Select("""
            SELECT sr.id, sr.selection_id, sr.reviewer_id, u.real_name AS reviewer_name,
                   sr.result,
                   CASE sr.result WHEN 1 THEN '通过' WHEN 2 THEN '驳回' ELSE '未知' END AS result_name,
                   sr.comment, sr.review_time
            FROM selection_review sr
            LEFT JOIN sys_user u ON u.id = sr.reviewer_id
            WHERE sr.selection_id = #{selectionId}
            ORDER BY sr.id DESC
            """)
    List<ReviewVO> selectBySelectionId(@Param("selectionId") Long selectionId);
}
