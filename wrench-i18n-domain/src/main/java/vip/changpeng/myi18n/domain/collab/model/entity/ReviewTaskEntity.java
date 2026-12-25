package vip.changpeng.myi18n.domain.collab.model.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 审校任务：分配给译员的翻译/审校工作项 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReviewTaskEntity {
    private Long id;
    private String title;
    private String namespace;
    private String locale;
    private String assignee;
    /** PENDING / DONE / CANCELLED */
    private String status;
    private LocalDateTime dueDate;
    private String note;
    private String createdBy;
    private LocalDateTime createTime;
    private String updatedBy;
    private LocalDateTime updateTime;
}
