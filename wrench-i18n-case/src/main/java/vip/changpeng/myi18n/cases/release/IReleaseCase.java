package vip.changpeng.myi18n.cases.release;

import vip.changpeng.myi18n.api.dto.admin.AuditResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.PointerResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseApprovalResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseDiffDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ValidationReportDTO;

import java.time.LocalDateTime;
import java.util.List;

public interface IReleaseCase {

    ValidationReportDTO validate();

    ReleaseResponseDTO publish(String operator, String note);

    ReleaseResponseDTO publish(String operator, String note, Long approvalId);

    ReleaseResponseDTO rollback(Long targetVersion, String reason, String operator);

    List<ReleaseResponseDTO> list();

    ReleaseResponseDTO detail(Long version);

    PointerResponseDTO pointer();

    ReleaseDiffDTO diff(Long fromVersion, Long toVersion);

    ReleaseDiffDTO draftDiff(Long baseVersion);

    void emergency(boolean disabled, String reason, LocalDateTime until, String operator);

    boolean autoRecoverEmergency();

    List<ReleaseApprovalResponseDTO> listApprovals(int limit);

    ReleaseApprovalResponseDTO submitApproval(String operator, String note, LocalDateTime publishAt);

    ReleaseApprovalResponseDTO approveApproval(Long id, String note, String operator);

    ReleaseApprovalResponseDTO rejectApproval(Long id, String note, String operator);

    ReleaseApprovalResponseDTO cancelApproval(Long id, String operator);

    int executeDueSchedules();

    List<AuditResponseDTO> audits(int limit);
}
