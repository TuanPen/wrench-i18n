package vip.changpeng.myi18n.trigger.http.admin;

import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vip.changpeng.myi18n.api.dto.admin.AuditResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.PointerResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ReleaseResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.ValidationReportDTO;
import vip.changpeng.myi18n.cases.release.IReleaseCase;
import vip.changpeng.myi18n.types.common.Response;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
public class ReleaseController {

    @Resource
    private IReleaseCase releaseCase;

    @PostMapping("/releases/validate")
    public Response<ValidationReportDTO> validate() {
        return Response.ok(releaseCase.validate());
    }

    @PostMapping("/releases/publish")
    public Response<ReleaseResponseDTO> publish(@RequestParam(required = false) String note,
                                                @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(releaseCase.publish(operator, note));
    }

    @PostMapping("/releases/{version}/rollback")
    public Response<ReleaseResponseDTO> rollback(@PathVariable Long version,
                                                 @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(releaseCase.rollback(version, operator));
    }

    @GetMapping("/releases")
    public Response<List<ReleaseResponseDTO>> list() {
        return Response.ok(releaseCase.list());
    }

    @GetMapping("/releases/{version}")
    public Response<ReleaseResponseDTO> detail(@PathVariable Long version) {
        return Response.ok(releaseCase.detail(version));
    }

    @GetMapping("/pointer")
    public Response<PointerResponseDTO> pointer() {
        return Response.ok(releaseCase.pointer());
    }

    @PostMapping("/pointer/emergency-disable")
    public Response<Void> emergencyDisable(@RequestHeader(value = "X-Operator", required = false) String operator) {
        releaseCase.emergency(true, operator);
        return Response.ok();
    }

    @PostMapping("/pointer/emergency-enable")
    public Response<Void> emergencyEnable(@RequestHeader(value = "X-Operator", required = false) String operator) {
        releaseCase.emergency(false, operator);
        return Response.ok();
    }

    @GetMapping("/audits")
    public Response<List<AuditResponseDTO>> audits(@RequestParam(required = false, defaultValue = "50") int limit) {
        return Response.ok(releaseCase.audits(limit));
    }
}
