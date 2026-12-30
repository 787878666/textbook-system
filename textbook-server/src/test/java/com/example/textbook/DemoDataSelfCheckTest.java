package com.example.textbook;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 直接执行仓库内的只读演示自检 SQL，防止演示名单、课程和申报版本样例在后续改动中漂移。
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:mysql://127.0.0.1:${INVENTORY_TEST_PORT}/textbook_d_test?serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true")
@EnabledIfEnvironmentVariable(named = "INVENTORY_TEST_PORT", matches = "[0-9]+")
class DemoDataSelfCheckTest {

    @Autowired JdbcTemplate db;

    @Test
    void readOnlyDemoSelfCheckReportsAllOkAndKeepsRosterBasesSeparate() throws Exception {
        String sql = Files.readString(Path.of("..", "sql", "20_phase1_demo_selfcheck.sql"), StandardCharsets.UTF_8);
        List<List<Map<String, Object>>> reports = new ArrayList<>();
        for (String raw : sql.split(";")) {
            String statement = raw.strip();
            if (statement.isEmpty() || !statement.contains("SELECT")) continue;
            reports.add(db.queryForList(statement));
        }
        assertEquals(5, reports.size(), "自检 SQL 应包含五组只读查询");
        assertEquals(17, reports.get(0).size(), "演示账号数");
        assertEquals(3, reports.get(1).size(), "教师课程样例数");
        assertEquals(3, reports.get(2).size(), "班级口径行数");
        assertEquals(3, reports.get(3).size(), "申报版本样例数");
        assertEquals(1, reports.get(4).size(), "同版二手样例数");
        for (List<Map<String, Object>> report : reports) {
            assertFalse(report.isEmpty());
            for (Map<String, Object> row : report) {
                assertEquals("OK", String.valueOf(row.get("status")), String.valueOf(row));
            }
        }
        Map<String, Object> first = reports.get(2).stream()
                .filter(r -> "SE2024-01".equals(r.get("class_no"))).findFirst().orElseThrow();
        assertEquals(45L, ((Number) first.get("planned_student_count")).longValue());
        assertEquals(6L, ((Number) first.get("enrolled_enabled_students")).longValue());
        assertEquals(6L, ((Number) first.get("declared_estimated_students")).longValue());

        Map<String, Object> javaSample = reports.get(3).stream()
                .filter(r -> "CS101".equals(r.get("course_code"))).findFirst().orElseThrow();
        assertEquals("第12版", javaSample.get("actual_edition"));
        assertEquals(0L, ((Number) javaSample.get("actual_accept_old_edition")).longValue());
        Map<String, Object> accountingSample = reports.get(3).stream()
                .filter(r -> "CS201".equals(r.get("course_code"))).findFirst().orElseThrow();
        assertEquals("第5版", accountingSample.get("actual_edition"));
        assertEquals(2L, ((Number) accountingSample.get("actual_book_role")).longValue());
    }
}
