package vip.changpeng.myi18n.api.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 审校任务 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReviewTaskDTO {
    private Long id;
    private String title;
    private String namespace;
    private String locale;
    private String assignee;
    private String status;
    private LocalDateTime dueDate;
    private String note;
    private String createdBy;
    private LocalDateTime createTime;
    private String updatedBy;
    private LocalDateTime updateTime;
}
