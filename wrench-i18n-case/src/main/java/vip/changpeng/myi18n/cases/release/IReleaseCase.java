package vip.changpeng.myi18n.cases.release;

import vip.changpeng.myi18n.api.dto.admin.AuditResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.PointerResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseDiffDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ValidationReportDTO;

import java.util.List;

public interface IReleaseCase {

    ValidationReportDTO validate();

    ReleaseResponseDTO publish(String operator, String note);

    ReleaseResponseDTO rollback(Long targetVersion, String operator);

    List<ReleaseResponseDTO> list();

    ReleaseResponseDTO detail(Long version);

    PointerResponseDTO pointer();

    ReleaseDiffDTO diff(Long fromVersion, Long toVersion);

    void emergency(boolean disabled, String reason, String operator);

    List<AuditResponseDTO> audits(int limit);
}
