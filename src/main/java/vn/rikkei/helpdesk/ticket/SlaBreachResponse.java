package vn.rikkei.helpdesk.ticket;

import java.time.LocalDateTime;

/** Một yêu cầu đang trễ SLA (Mục 4.2.2). */
public record SlaBreachResponse(Long id, String subject, String priority, String status,
                                LocalDateTime createdAt, long hoursOpen, int slaHours) {
}
