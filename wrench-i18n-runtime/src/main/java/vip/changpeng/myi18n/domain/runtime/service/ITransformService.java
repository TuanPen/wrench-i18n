package vip.changpeng.myi18n.domain.runtime.service;

import vip.changpeng.myi18n.domain.runtime.model.entity.TransformCommandEntity;
import vip.changpeng.myi18n.domain.runtime.model.valobj.TransformResultVO;

public interface ITransformService {

    TransformResultVO transform(TransformCommandEntity command);
}
