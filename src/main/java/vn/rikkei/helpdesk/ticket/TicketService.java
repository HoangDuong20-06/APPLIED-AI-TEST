package vn.rikkei.helpdesk.ticket;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.helpdesk.common.BadRequestException;
import vn.rikkei.helpdesk.common.BusinessException;
import vn.rikkei.helpdesk.common.PageResponse;
import vn.rikkei.helpdesk.common.ResourceNotFoundException;

@Service
@Transactional
public class TicketService {

    /** Các bước chuyển trạng thái được phép (Mục 3.4). */
    static final Map<String, List<String>> CHUYEN = Map.of(
            "OPEN", List.of("IN_PROGRESS"),
            "IN_PROGRESS", List.of("RESOLVED"),
            "RESOLVED", List.of("CLOSED", "IN_PROGRESS"),
            "CLOSED", List.of());

    /** Số giờ tối đa được phép mở theo mức ưu tiên (Mục 4.2.2). */
    static final Map<String, Integer> SLA_HOURS = Map.of(
            "URGENT", 4,
            "HIGH", 24,
            "MEDIUM", 72,
            "LOW", 168);

    private static final List<String> STATUSES = List.of("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED");
    private static final List<String> PRIORITIES = List.of("LOW", "MEDIUM", "HIGH", "URGENT");

    private final TicketRepository ticketRepository;

    public TicketService(TicketRepository ticketRepository) {
        this.ticketRepository = ticketRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<TicketResponse> search(String status, String priority, int page, int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw new BadRequestException("page phải >= 0, size từ 1 đến 50");
        }
        // Mới nhất trước: createdAt giảm dần, bằng nhau thì id giảm dần (Mục 3.4 – B1).
        PageRequest p = PageRequest.of(page, size,
                Sort.by("createdAt").descending().and(Sort.by("id").descending()));
        return PageResponse.from(ticketRepository.search(status, priority, p).map(TicketResponse::from));
    }

    @Transactional(readOnly = true)
    public TicketResponse getById(Long id) {
        return TicketResponse.from(tim(id));
    }

    public TicketResponse create(CreateTicketRequest req) {
        Ticket t = new Ticket();
        t.setCustomerEmail(req.customerEmail().trim().toLowerCase());
        t.setSubject(req.subject().trim());
        t.setBody(req.body().trim());
        t.setPriority(req.priority() == null ? "MEDIUM" : req.priority());
        t.setStatus("OPEN");
        t.setCreatedAt(LocalDateTime.now().withNano(0));
        return TicketResponse.from(ticketRepository.save(t));
    }

    public TicketResponse changeStatus(Long id, String moi) {
        Ticket t = tim(id);
        if (!CHUYEN.get(t.getStatus()).contains(moi)) {
            throw new BusinessException(HttpStatus.CONFLICT, "INVALID_TRANSITION",
                    "Không chuyển được từ " + t.getStatus() + " sang " + moi);
        }
        t.setStatus(moi);
        // B3: resolvedAt chỉ được ghi khi yêu cầu chuyển sang RESOLVED, và xoá khi mở lại.
        if (moi.equals("RESOLVED")) {
            t.setResolvedAt(LocalDateTime.now().withNano(0));
        }
        if (moi.equals("IN_PROGRESS")) {
            t.setResolvedAt(null);
        }
        return TicketResponse.from(t);
    }

    /** Mục 4.2.1 – Phân công yêu cầu. */
    public TicketResponse assign(Long id, String assignee) {
        Ticket t = tim(id);
        if (t.getStatus().equals("RESOLVED") || t.getStatus().equals("CLOSED")) {
            throw new BusinessException(HttpStatus.CONFLICT, "INVALID_STATE",
                    "Không phân công được yêu cầu đang " + t.getStatus());
        }
        t.setAssignee(assignee.trim().toLowerCase());
        if (t.getStatus().equals("OPEN")) {
            t.setStatus("IN_PROGRESS");
        }
        return TicketResponse.from(t);
    }

    /** Mục 4.2.2 – Danh sách yêu cầu trễ SLA. */
    @Transactional(readOnly = true)
    public List<SlaBreachResponse> slaBreaches() {
        LocalDateTime now = LocalDateTime.now();
        List<SlaBreachResponse> ketQua = new ArrayList<>();
        for (Ticket t : ticketRepository.findByStatusIn(List.of("OPEN", "IN_PROGRESS"))) {
            int slaHours = SLA_HOURS.getOrDefault(t.getPriority(), Integer.MAX_VALUE);
            long hoursOpen = ChronoUnit.HOURS.between(t.getCreatedAt(), now);
            if (hoursOpen > slaHours) {
                ketQua.add(new SlaBreachResponse(t.getId(), t.getSubject(), t.getPriority(), t.getStatus(),
                        t.getCreatedAt(), hoursOpen, slaHours));
            }
        }
        // Mức trễ giảm dần; bằng nhau thì id tăng dần.
        ketQua.sort(Comparator
                .comparingLong((SlaBreachResponse r) -> r.hoursOpen() - r.slaHours()).reversed()
                .thenComparingLong(SlaBreachResponse::id));
        return ketQua;
    }

    /** Mục 4.2.3 – Thống kê yêu cầu, luôn đủ 4 khoá mỗi nhóm. */
    @Transactional(readOnly = true)
    public TicketStatsResponse stats() {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (String s : STATUSES) {
            byStatus.put(s, ticketRepository.countByStatus(s));
        }
        Map<String, Long> byPriority = new LinkedHashMap<>();
        for (String p : PRIORITIES) {
            byPriority.put(p, ticketRepository.countByPriority(p));
        }
        return new TicketStatsResponse(ticketRepository.count(), byStatus, byPriority);
    }

    Ticket tim(Long id) {
        return ticketRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy yêu cầu hỗ trợ id=" + id));
    }
}
