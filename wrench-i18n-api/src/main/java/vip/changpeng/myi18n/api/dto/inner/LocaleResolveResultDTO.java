package vip.changpeng.myi18n.api.dto.inner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 语言协商结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LocaleResolveResultDTO {

    private String requested;
    private String resolved;
    @Builder.Default
    private List<String> chain = new ArrayList<>();
    private String direction;
}
