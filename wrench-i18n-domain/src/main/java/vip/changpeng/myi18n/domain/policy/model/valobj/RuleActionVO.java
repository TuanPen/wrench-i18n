package vip.changpeng.myi18n.domain.policy.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vip.changpeng.myi18n.domain.catalog.model.valobj.MissingPolicyEnumVO;
import vip.changpeng.myi18n.types.enums.ResponseCode;
import vip.changpeng.myi18n.types.exception.AppException;

import java.util.ArrayList;
import java.util.List;

/**
 * 命中规则后执行的动作。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RuleActionVO {

    private TransformModeEnumVO mode;
    /** TRANSLATE 时生效的命名空间；为空表示 key 自带命名空间 */
    @Builder.Default
    private List<String> namespaces = new ArrayList<>();
    @Builder.Default
    private List<String> mappingSetIds = new ArrayList<>();
    @Builder.Default
    private List<FieldMappingVO> fieldMappings = new ArrayList<>();
    @Builder.Default
    private List<FieldFormatVO> fieldFormats = new ArrayList<>();
    private MissingPolicyEnumVO missingPolicy;

    public void validate() {
        if (mode == null) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "rule action mode is required");
        }
        namespaces = RuleConditionVO.cleanStrings(namespaces);
        mappingSetIds = RuleConditionVO.cleanStrings(mappingSetIds);
        if (fieldMappings != null) {
            for (FieldMappingVO fm : fieldMappings) {
                if (fm == null || fm.getSelector() == null || fm.getSelector().isBlank()
                        || fm.getMappingSetId() == null || fm.getMappingSetId().isBlank()) {
                    throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "field mapping requires selector and mappingSetId");
                }
                fm.setSelector(fm.getSelector().trim());
                fm.setMappingSetId(fm.getMappingSetId().trim());
            }
        }
        if (fieldFormats != null) {
            for (FieldFormatVO ff : fieldFormats) {
                if (ff == null || ff.getSelector() == null || ff.getSelector().isBlank()
                        || ff.getFormatKey() == null || ff.getFormatKey().isBlank()) {
                    throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "field format requires selector and formatKey");
                }
                ff.setSelector(ff.getSelector().trim());
                ff.setFormatKey(ff.getFormatKey().trim());
            }
        }
    }
}
