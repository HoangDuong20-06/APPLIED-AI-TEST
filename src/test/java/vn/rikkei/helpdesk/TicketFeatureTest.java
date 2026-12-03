package vn.rikkei.helpdesk;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Kiểm tra các tính năng mới của Mục 4.2: phân công, SLA, thống kê. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TicketFeatureTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void assign_openChuyenInProgress_vaLuuEmailChuThuong() throws Exception {
        mvc.perform(post("/api/tickets/4/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee\":\"CS5@HelpDesk.VN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignee").value("cs5@helpdesk.vn"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void assign_inProgressGiuNguyenTrangThai() throws Exception {
        mvc.perform(post("/api/tickets/2/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee\":\"cs9@helpdesk.vn\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignee").value("cs9@helpdesk.vn"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void assign_emailSaiTra400ValidationFailed() throws Exception {
        mvc.perform(post("/api/tickets/4/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee\":\"khong-phai-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
    }

    @Test
    void assign_khongCoYeuCauTra404() throws Exception {
        mvc.perform(post("/api/tickets/9999/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee\":\"cs5@helpdesk.vn\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void assign_yeuCauDaResolvedTra409InvalidState() throws Exception {
        mvc.perform(post("/api/tickets/3/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignee\":\"cs5@helpdesk.vn\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));
    }

    @Test
    void slaBreaches_dungTapVaThuTu() throws Exception {
        // id 1: HIGH, mở 30h > 24h (trễ 6h). id 2: URGENT, mở 6h > 4h (trễ 2h).
        // id 3 RESOLVED và id 4 LOW 2h không tính.
        mvc.perform(get("/api/tickets/sla-breaches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].priority").value("HIGH"))
                .andExpect(jsonPath("$[0].status").value("OPEN"))
                .andExpect(jsonPath("$[0].hoursOpen").value(30))
                .andExpect(jsonPath("$[0].slaHours").value(24))
                .andExpect(jsonPath("$[0].subject").value("Không đăng nhập được"))
                .andExpect(jsonPath("$[1].id").value(2))
                .andExpect(jsonPath("$[1].hoursOpen").value(6))
                .andExpect(jsonPath("$[1].slaHours").value(4));
    }

    @Test
    void stats_duKhoaVaDungSoLieu() throws Exception {
        mvc.perform(get("/api/tickets/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.byStatus.OPEN").value(2))
                .andExpect(jsonPath("$.byStatus.IN_PROGRESS").value(1))
                .andExpect(jsonPath("$.byStatus.RESOLVED").value(1))
                .andExpect(jsonPath("$.byStatus.CLOSED").value(0))
                .andExpect(jsonPath("$.byPriority.LOW").value(1))
                .andExpect(jsonPath("$.byPriority.MEDIUM").value(1))
                .andExpect(jsonPath("$.byPriority.HIGH").value(1))
                .andExpect(jsonPath("$.byPriority.URGENT").value(1));
    }
}
