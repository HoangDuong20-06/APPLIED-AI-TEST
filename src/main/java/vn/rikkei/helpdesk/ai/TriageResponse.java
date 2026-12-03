package vn.rikkei.helpdesk.ai;

import java.util.List;

/** Kết quả gợi ý phân loại yêu cầu (Mục 4.3.1). */
public record TriageResponse(String category, String priority, List<ArticleRef> articles,
                             String replyDraft, boolean needsReview, String model) {

    public record ArticleRef(Long id, String title) {
    }
}
