package vip.changpeng.myi18n.domain.runtime.service.locale;

import vip.changpeng.myi18n.domain.runtime.model.aggregate.CompiledSnapshotAggregate;
import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.LocaleContextVO;

public interface ILocaleResolveService {

    LocaleContextVO resolve(TransformCommandEntity command, CompiledSnapshotAggregate snapshot);
}
