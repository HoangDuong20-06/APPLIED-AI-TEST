package vn.rikkei.helpdesk.ticket;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** Body của POST /api/tickets/{id}/assign (Mục 4.2.1). */
public record AssignTicketRequest(
        @NotBlank(message = "assignee là bắt buộc")
        @Email(message = "assignee phải là địa chỉ email hợp lệ") String assignee) {
}
