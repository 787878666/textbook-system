package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.common.PageResult;
import com.example.textbook.dto.TextbookFeedbackDTO;
import com.example.textbook.entity.TextbookFeedback;
import com.example.textbook.mapper.SelectionReferenceMapper;
import com.example.textbook.mapper.TeacherPortalMapper;
import com.example.textbook.vo.TeacherFulfillmentVO;
import com.example.textbook.vo.TeacherHistoryVO;
import com.example.textbook.vo.TextbookFeedbackVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TeacherPortalService {

    private final TeacherPortalMapper portalMapper;
    private final SelectionReferenceMapper referenceMapper;

    public List<TeacherFulfillmentVO> fulfillment() {
        return portalMapper.selectFulfillment(UserContext.getUserId());
    }

    public PageResult<TeacherHistoryVO> history(Integer result, String keyword,
                                                Integer page, Integer size) {
        int p = normalizePage(page);
        int s = normalizeSize(size);
        String kw = trimToNull(keyword);
        Long teacherId = UserContext.getUserId();
        long total = portalMapper.countHistory(teacherId, result, kw);
        List<TeacherHistoryVO> list = portalMapper.selectHistory(
                teacherId, result, kw, (p - 1) * s, s);
        return new PageResult<>(total, list);
    }

    public PageResult<TextbookFeedbackVO> feedbackPage(Integer page, Integer size) {
        int p = normalizePage(page);
        int s = normalizeSize(size);
        Long teacherId = UserContext.getUserId();
        long total = portalMapper.countFeedback(teacherId);
        List<TextbookFeedbackVO> list = portalMapper.selectFeedback(
                teacherId, (p - 1) * s, s);
        return new PageResult<>(total, list);
    }

    public Long createFeedback(TextbookFeedbackDTO dto) {
        if (referenceMapper.selectActiveTextbook(dto.getTextbookId()) == null) {
            throw new BizException(400, "所选教材不存在或已停用");
        }
        TextbookFeedback feedback = new TextbookFeedback();
        feedback.setTeacherId(UserContext.getUserId());
        feedback.setTextbookId(dto.getTextbookId());
        feedback.setFeedbackType(dto.getFeedbackType());
        feedback.setContent(dto.getContent().trim());
        portalMapper.insertFeedback(feedback);
        return feedback.getId();
    }

    private int normalizePage(Integer page) {
        return page == null || page < 1 ? 1 : page;
    }

    private int normalizeSize(Integer size) {
        return size == null || size < 1 ? 10 : Math.min(size, 100);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
