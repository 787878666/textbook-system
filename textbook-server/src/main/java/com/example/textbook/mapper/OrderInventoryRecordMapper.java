package com.example.textbook.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

/**
 * C 模块写库存流水（inventory_record）。
 * <p>
 * 沿用建表脚本定义的 change_type：
 * 6 新书预占、7 新书预占释放、2 新书发放出库；
 * 旧书的预占 / 释放 / 发放在建表脚本中没有对应类型，这里约定扩展：
 * 10 旧书预占、11 旧书预占释放、12 旧书发放出库（口径同 used_stock / used_locked_stock）。
 * D 模块做流水统计时需要一并识别 10/11/12。
 */
public interface OrderInventoryRecordMapper {

    int CHANGE_NEW_LOCK = 6;
    int CHANGE_NEW_UNLOCK = 7;
    int CHANGE_NEW_ISSUE = 2;
    int CHANGE_USED_LOCK = 10;
    int CHANGE_USED_UNLOCK = 11;
    int CHANGE_USED_ISSUE = 12;

    @Insert("""
            INSERT INTO inventory_record
                (textbook_id, change_type, quantity, before_stock, after_stock,
                 ref_type, ref_id, operator_id, remark)
            VALUES
                (#{textbookId}, #{changeType}, #{quantity}, #{beforeStock}, #{afterStock},
                 #{refType}, #{refId}, #{operatorId}, #{remark})
            """)
    int insert(@Param("textbookId") Long textbookId,
               @Param("changeType") int changeType,
               @Param("quantity") int quantity,
               @Param("beforeStock") int beforeStock,
               @Param("afterStock") int afterStock,
               @Param("refType") String refType,
               @Param("refId") Long refId,
               @Param("operatorId") Long operatorId,
               @Param("remark") String remark);
}
