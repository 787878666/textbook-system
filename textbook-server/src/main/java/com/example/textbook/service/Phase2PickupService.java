package com.example.textbook.service;

import com.example.textbook.auth.UserContext;
import com.example.textbook.common.BizException;
import com.example.textbook.entity.OrderBatch;
import com.example.textbook.entity.PickupSlot;
import com.example.textbook.entity.SysUser;
import com.example.textbook.mapper.OrderBatchMapper;
import com.example.textbook.mapper.OrderFulfillmentMapper;
import com.example.textbook.mapper.Phase2CoreMapper;
import com.example.textbook.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 领书预约地点与时段。容量按有效预约计数并在时段行锁内校验。
 */
@Service
@RequiredArgsConstructor
public class Phase2PickupService {

    private final Phase2CoreMapper core;
    private final OrderFulfillmentMapper fulfillment;
    private final OrderBatchMapper batchMapper;
    private final SysUserMapper userMapper;

    private Long lng(Object v) {
        return v == null ? null : (v instanceof Number n ? n.longValue() : Long.parseLong(v.toString()));
    }

    private int integer(Object v) {
        return v == null ? 0 : (v instanceof Number n ? n.intValue() : Integer.parseInt(v.toString()));
    }

    private Map<String, Object> slotView(Map<String, Object> row, boolean withBookings) {
        Map<String, Object> m = new LinkedHashMap<>();
        Long id = lng(row.get("id"));
        int capacity = integer(row.get("capacity"));
        int booked = integer(row.get("bookedCount"));
        m.put("id", id);
        m.put("batchId", lng(row.get("batchId")));
        m.put("location", row.get("location"));
        m.put("startTime", row.get("startTime"));
        m.put("endTime", row.get("endTime"));
        m.put("capacity", capacity);
        m.put("bookedCount", booked);
        m.put("remaining", Math.max(capacity - booked, 0));
        m.put("active", integer(row.get("active")) == 1);
        if (withBookings) m.put("bookings", core.selectSlotBookings(id));
        return m;
    }

    public List<Map<String, Object>> adminSlots(Long batchId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : core.selectPickupSlots(batchId)) out.add(slotView(row, true));
        return out;
    }

    public Map<String, Object> studentPickup(Long batchId) {
        if (batchId == null) throw new BizException(400, "请选择领书批次");
        Long studentId = UserContext.getUserId();
        if (core.countStudentInBatch(studentId, batchId) == 0) {
            throw new BizException(403, "只能查看本人课程所在批次的领书安排");
        }
        List<Map<String, Object>> slots = new ArrayList<>();
        for (Map<String, Object> row : core.selectPickupSlots(batchId)) slots.add(slotView(row, false));
        Map<String, Object> appointment = core.selectAppointment(batchId, studentId);
        if (appointment != null) {
            Map<String, Object> av = new LinkedHashMap<>(appointment);
            av.put("statusName", switch (String.valueOf(appointment.get("status"))) {
                case "BOOKED" -> "已预约";
                case "CANCELLED" -> "已取消";
                case "COMPLETED" -> "已完成";
                default -> String.valueOf(appointment.get("status"));
            });
            appointment = av;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("batchId", batchId);
        out.put("slots", slots);
        out.put("appointment", appointment);
        out.put("canBook", core.countPickupOrders(studentId, batchId) > 0);
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createSlot(Long batchId, String location, LocalDateTime startTime,
                           LocalDateTime endTime, Integer capacity) {
        OrderBatch batch = batchMapper.selectById(batchId);
        if (batch == null) throw new BizException(404, "征订批次不存在");
        if (batch.getFlowMode() == null || batch.getFlowMode() != 1) {
            throw new BizException(400, "旧整笔批次不使用新的领书预约");
        }
        if (batch.getStatus() == null || batch.getStatus() > 2) throw new BizException(400, "批次已结束，不能再设领书时段");
        if (location == null || location.trim().isEmpty()) throw new BizException(400, "请填写领书地点");
        if (startTime == null || endTime == null || !endTime.isAfter(startTime)) {
            throw new BizException(400, "结束时间必须晚于开始时间");
        }
        if (!endTime.isAfter(LocalDateTime.now())) throw new BizException(400, "领书时段必须晚于当前时间");
        if (capacity == null || capacity <= 0) throw new BizException(400, "容纳人数必须为正整数");
        PickupSlot slot = new PickupSlot();
        slot.setBatchId(batchId);
        slot.setLocation(location.trim());
        slot.setStartTime(startTime);
        slot.setEndTime(endTime);
        slot.setCapacity(capacity);
        slot.setCreatedBy(UserContext.getUserId());
        core.insertPickupSlot(slot);
        return slot.getId();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Long book(Long slotId) {
        Long userId = UserContext.getUserId();
        SysUser user = userMapper.selectById(userId);
        if (user == null || !"STUDENT".equals(user.getRole()) || user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException(403, "仅启用学生可预约领书");
        }
        if (slotId == null) throw new BizException(400, "请选择领书时段");
        PickupSlot slot = core.lockPickupSlot(slotId);
        if (slot == null || slot.getActive() == null || slot.getActive() != 1) throw new BizException(404, "领书时段不存在或已停用");
        if (!slot.getEndTime().isAfter(LocalDateTime.now())) throw new BizException(400, "该领书时段已结束");
        if (core.countStudentInBatch(userId, slot.getBatchId()) == 0) {
            throw new BizException(403, "只能预约本人课程所在批次的领书时段");
        }
        // 同批预约、发放、结案按批次串行。允许有待领订单的学生提前预约未来时段。
        fulfillment.lockBatch(slot.getBatchId());
        if (core.countPickupOrders(userId, slot.getBatchId()) == 0) {
            throw new BizException(400, "本批次没有已付款且待领取的教材，暂不能预约");
        }
        Map<String, Object> existing = core.selectAppointment(slot.getBatchId(), userId);
        if (existing != null) {
            String status = String.valueOf(existing.get("status"));
            Long existingSlot = lng(existing.get("slotId"));
            if ("COMPLETED".equals(status)) throw new BizException(400, "本批次领书已完成，无需再次预约");
            if ("BOOKED".equals(status)) {
                if (slotId.equals(existingSlot)) return lng(existing.get("id"));
                throw new BizException(400, "已预约本批次其他时段，请先取消原预约");
            }
        }
        if (core.countSlotBooked(slotId) >= slot.getCapacity()) throw new BizException(400, "该领书时段已约满，请选择其他时段");
        if (existing != null) {
            Long id = lng(existing.get("id"));
            if (core.rebookAppointment(id, slotId) != 1) throw new BizException(400, "预约状态已变化，请重试");
            return id;
        }
        core.insertAppointment(slotId, slot.getBatchId(), userId);
        Map<String, Object> created = core.selectAppointment(slot.getBatchId(), userId);
        return lng(created.get("id"));
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancel(Long appointmentId) {
        if (appointmentId == null) throw new BizException(400, "请选择预约记录");
        Map<String, Object> row = core.lockAppointment(appointmentId);
        if (row == null) throw new BizException(404, "预约记录不存在");
        if (!UserContext.getUserId().equals(lng(row.get("studentId")))) {
            throw new BizException(403, "只能取消本人的领书预约");
        }
        if ("CANCELLED".equals(row.get("status"))) return;
        if (!"BOOKED".equals(row.get("status"))) throw new BizException(400, "当前预约状态不能取消");
        if (core.cancelAppointment(appointmentId) != 1) throw new BizException(400, "预约状态已变化，请刷新重试");
    }

    @Transactional(rollbackFor = Exception.class)
    public void deactivateSlot(Long slotId) {
        PickupSlot slot = core.lockPickupSlot(slotId);
        if (slot == null || slot.getActive() == null || slot.getActive() != 1) throw new BizException(404, "领书时段不存在或已停用");
        if (core.countSlotBooked(slotId) > 0) throw new BizException(400, "该时段仍有有效预约，请先联系学生改约或取消");
        core.deactivatePickupSlot(slotId);
    }
}
