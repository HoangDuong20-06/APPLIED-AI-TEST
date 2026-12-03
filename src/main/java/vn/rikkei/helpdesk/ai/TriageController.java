package vn.rikkei.helpdesk.ai;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

/** Mục 4.3 – endpoint chỉ gợi ý, không lưu vào CSDL. */
@RestController
@RequestMapping("/api/ai")
public class TriageController {

    private final TriageService triageService;

    public TriageController(TriageService triageService) {
        this.triageService = triageService;
    }

    @PostMapping("/triage")
    public TriageResponse triage(@Valid @RequestBody TriageRequest req) {
        return triageService.triage(req.subject(), req.body());
    }
}
