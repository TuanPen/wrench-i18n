package vip.changpeng.myi18n.trigger.http.admin;

import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vip.changpeng.myi18n.api.dto.admin.KeyResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.KeySaveRequestDTO;
import vip.changpeng.myi18n.api.dto.admin.TranslationUpsertRequestDTO;
import vip.changpeng.myi18n.cases.catalog.IKeyCase;
import vip.changpeng.myi18n.types.common.Response;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/keys")
public class KeyController {

    @Resource
    private IKeyCase keyCase;

    @GetMapping
    public Response<List<KeyResponseDTO>> list(@RequestParam(required = false) String namespace) {
        return Response.ok(keyCase.list(namespace));
    }

    @GetMapping("/{id}")
    public Response<KeyResponseDTO> get(@PathVariable Long id) {
        return Response.ok(keyCase.get(id));
    }

    @PostMapping
    public Response<KeyResponseDTO> save(@RequestBody @Valid KeySaveRequestDTO request,
                                         @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(keyCase.save(request, operator));
    }

    @PutMapping("/{id}/translations/{locale}")
    public Response<KeyResponseDTO> upsertTranslation(@PathVariable Long id,
                                                      @PathVariable String locale,
                                                      @RequestBody @Valid TranslationUpsertRequestDTO request,
                                                      @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(keyCase.upsertTranslation(id, locale, request, operator));
    }

    @PostMapping("/{id}/translations/{locale}/review")
    public Response<KeyResponseDTO> review(@PathVariable Long id,
                                           @PathVariable String locale,
                                           @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(keyCase.review(id, locale, operator));
    }

    @PostMapping("/{id}/deprecate")
    public Response<KeyResponseDTO> deprecate(@PathVariable Long id,
                                              @RequestHeader(value = "X-Operator", required = false) String operator) {
        return Response.ok(keyCase.deprecate(id, operator));
    }
}
