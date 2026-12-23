package vip.changpeng.myi18n.domain.release.service.filter;

import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.domain.catalog.model.aggregate.KeyAggregate;
import vip.changpeng.myi18n.domain.release.model.entity.ReleaseValidateBackEntity;
import vip.changpeng.myi18n.domain.release.model.entity.ReleaseValidateCommandEntity;

@Component
public class LegacyMarkerGateFilter implements IReleaseGateFilter {

    @Override
    public void doFilter(ReleaseValidateCommandEntity command, ReleaseValidateBackEntity back) {
        if (command.getKeys() == null) {
            return;
        }
        for (KeyAggregate key : command.getKeys()) {
            if (key.isDeprecated() && key.getLegacyKeys() != null && !key.getLegacyKeys().isBlank()) {
                back.addWarning("deprecated key still declares legacy aliases: " + key.getFullKey());
            }
        }
    }
}
