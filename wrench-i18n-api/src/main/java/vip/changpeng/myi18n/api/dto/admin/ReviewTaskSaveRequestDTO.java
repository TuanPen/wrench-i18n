package vip.changpeng.myi18n.api.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 创建审校任务请求 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReviewTaskSaveRequestDTO {
    private String title;
    private String namespace;
    private String locale;
    private String assignee;
    private LocalDateTime dueDate;
    private String note;
}
