package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.dto.BatchReviewDTO;
import com.example.textbook.dto.ReviewDTO;
import com.example.textbook.entity.SelectionReview;
import com.example.textbook.mapper.SelectionReviewMapper;
import com.example.textbook.mapper.TextbookSelectionMapper;
import com.example.textbook.vo.BatchReviewResultVO;
import com.example.textbook.vo.ReviewVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class SelectionReviewService {

    private final TextbookSelectionMapper selectionMapper;
    private final SelectionReviewMapper reviewMapper;

    public List<ReviewVO> history(Long selectionId) {
        if (selectionMapper.selectById(selectionId) == null) {
            throw new BizException(404, "申报记录不存在");
        }
        return reviewMapper.selectBySelectionId(selectionId);
    }

    @Transactional(rollbackFor = Exception.class)
    public BatchReviewResultVO batchReview(BatchReviewDTO dto) {
        String comment = trimToNull(dto.getComment());
        if (dto.getResult() == 2 && comment == null) {
            throw new BizException(400, "批量驳回时必须填写审核意见");
        }

        List<Long> ids = dto.getIds().stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            throw new BizException(400, "请选择要审核的申报");
        }

        ReviewDTO reviewDTO = new ReviewDTO();
        reviewDTO.setResult(dto.getResult());
        reviewDTO.setComment(comment);
        for (Long id : ids) {
            review(id, reviewDTO);
        }
        return new BatchReviewResultVO(ids.size(), ids.size());
    }

    @Transactional(rollbackFor = Exception.class)
    public void review(Long selectionId, ReviewDTO dto) {
        if (selectionMapper.selectById(selectionId) == null) {
            throw new BizException(404, "申报记录不存在");
        }
        String comment = trimToNull(dto.getComment());
        if (dto.getResult() == 2 && comment == null) {
            throw new BizException(400, "驳回时必须填写审核意见");
        }

        int updated = selectionMapper.updateStatusIfPending(selectionId, dto.getResult());
        if (updated == 0) {
            throw new BizException(400, "该申报已审核或已撤回，请刷新列表");
        }

        SelectionReview review = new SelectionReview();
        review.setSelectionId(selectionId);
        review.setReviewerId(UserContext.getUserId());
        review.setResult(dto.getResult());
        review.setComment(comment);
        reviewMapper.insert(review);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
