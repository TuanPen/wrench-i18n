package vip.changpeng.myi18n.trigger.http.admin;

import jakarta.annotation.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vip.changpeng.myi18n.api.dto.admin.AuditResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.PointerResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseApprovalResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseDiffDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ValidationReportDTO;
import vip.changpeng.myi18n.cases.release.IReleaseCase;
import vip.changpeng.myi18n.types.common.Response;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
public class ReleaseController {

    @Resource
    private IReleaseCase releaseCase;

    @PostMapping("/releases/validate")
    @PreAuthorize("@ss.hasPermi('i18n:release:publish')")
    public Response<ValidationReportDTO> validate() {
        return Response.ok(releaseCase.validate());
    }

    @PostMapping("/releases/publish")
    @PreAuthorize("@ss.hasPermi('i18n:release:publish')")
    public Response<ReleaseResponseDTO> publish(@RequestParam(required = false) String note,
                                                @RequestParam(required = false) Long approvalId,
                                                @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(releaseCase.publish(operator, note, approvalId));
    }

    @PostMapping("/releases/{version}/rollback")
    @PreAuthorize("@ss.hasPermi('i18n:release:rollback')")
    public Response<ReleaseResponseDTO> rollback(@PathVariable Long version,
                                                 @RequestParam(required = false) String reason,
                                                 @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(releaseCase.rollback(version, reason, operator));
    }

    @GetMapping("/releases")
    @PreAuthorize("@ss.hasPermi('i18n:release:list')")
    public Response<List<ReleaseResponseDTO>> list() {
        return Response.ok(releaseCase.list());
    }

    @GetMapping("/releases/draft-diff")
    @PreAuthorize("@ss.hasPermi('i18n:release:list')")
    public Response<ReleaseDiffDTO> draftDiff(@RequestParam(required = false) Long from) {
        return Response.ok(releaseCase.draftDiff(from));
    }

    @GetMapping("/releases/{version}")
    @PreAuthorize("@ss.hasPermi('i18n:release:list')")
    public Response<ReleaseResponseDTO> detail(@PathVariable Long version) {
        return Response.ok(releaseCase.detail(version));
    }

    @GetMapping("/releases/diff")
    @PreAuthorize("@ss.hasPermi('i18n:release:list')")
    public Response<ReleaseDiffDTO> diff(@RequestParam Long from, @RequestParam Long to) {
        return Response.ok(releaseCase.diff(from, to));
    }

    // ==================== 发布审批与定时发布 ====================

    @GetMapping("/releases/approvals")
    @PreAuthorize("@ss.hasPermi('i18n:release:list')")
    public Response<List<ReleaseApprovalResponseDTO>> approvals(
            @RequestParam(required = false, defaultValue = "50") int limit) {
        return Response.ok(releaseCase.listApprovals(limit));
    }

    @PostMapping("/releases/approvals")
    @PreAuthorize("@ss.hasPermi('i18n:release:publish')")
    public Response<ReleaseApprovalResponseDTO> submitApproval(
            @RequestParam(required = false) String note,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime publishAt,
            @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(releaseCase.submitApproval(operator, note, publishAt));
    }

    @PostMapping("/releases/approvals/{id}/approve")
    @PreAuthorize("@ss.hasPermi('i18n:release:approve')")
    public Response<ReleaseApprovalResponseDTO> approveApproval(
            @PathVariable Long id,
            @RequestParam(required = false) String note,
            @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(releaseCase.approveApproval(id, note, operator));
    }

    @PostMapping("/releases/approvals/{id}/reject")
    @PreAuthorize("@ss.hasPermi('i18n:release:approve')")
    public Response<ReleaseApprovalResponseDTO> rejectApproval(
            @PathVariable Long id,
            @RequestParam(required = false) String note,
            @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(releaseCase.rejectApproval(id, note, operator));
    }

    @PostMapping("/releases/approvals/{id}/cancel")
    @PreAuthorize("@ss.hasPermi('i18n:release:publish')")
    public Response<ReleaseApprovalResponseDTO> cancelApproval(
            @PathVariable Long id,
            @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(releaseCase.cancelApproval(id, operator));
    }

    // ==================== 指针与应急 ====================

    @GetMapping("/pointer")
    @PreAuthorize("@ss.hasPermi('i18n:release:list')")
    public Response<PointerResponseDTO> pointer() {
        return Response.ok(releaseCase.pointer());
    }

    /** 全局应急横幅使用：任意登录用户可读取应急状态 */
    @GetMapping("/pointer/status")
    public Response<PointerResponseDTO> pointerStatus() {
        return Response.ok(releaseCase.pointer());
    }

    @PostMapping("/pointer/emergency-disable")
    @PreAuthorize("@ss.hasPermi('i18n:release:emergency')")
    public Response<Void> emergencyDisable(
            @RequestParam(required = false) String reason,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime until,
            @RequestHeader(value = "X-Operator", required = false) String operator) {
        releaseCase.emergency(true, reason, until, operator);
        return Response.ok();
    }

    @PostMapping("/pointer/emergency-enable")
    @PreAuthorize("@ss.hasPermi('i18n:release:emergency')")
    public Response<Void> emergencyEnable(@RequestParam(required = false) String reason,
                                          @RequestHeader(value = "X-Operator", required = false) String operator) {
        releaseCase.emergency(false, reason, null, operator);
        return Response.ok();
    }

    @GetMapping("/audits")
    @PreAuthorize("@ss.hasPermi('i18n:audit:list')")
    public Response<List<AuditResponseDTO>> audits(@RequestParam(required = false, defaultValue = "50") int limit) {
        return Response.ok(releaseCase.audits(limit));
    }
}
