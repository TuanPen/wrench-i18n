package vip.changpeng.myi18n.trigger.http.admin;

import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vip.changpeng.myi18n.api.dto.admin.NamespaceResponseDTO;
import vip.changpeng.myi18n.api.dto.admin.NamespaceSaveRequestDTO;
import vip.changpeng.myi18n.cases.catalog.INamespaceCase;
import vip.changpeng.myi18n.types.common.Response;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/namespaces")
public class NamespaceController {

    @Resource
    private INamespaceCase namespaceCase;

    @GetMapping
    public Response<List<NamespaceResponseDTO>> list() {
        return Response.ok(namespaceCase.list());
    }

    @PutMapping
    public Response<NamespaceResponseDTO> save(@RequestBody @Valid NamespaceSaveRequestDTO request) {
        return Response.ok(namespaceCase.save(request));
    }
}
