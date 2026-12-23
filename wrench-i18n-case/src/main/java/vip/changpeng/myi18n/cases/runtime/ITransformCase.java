package vip.changpeng.myi18n.cases.runtime;

import vip.changpeng.myi18n.api.dto.inner.LocaleResolveResultDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformCommandDTO;
import vip.changpeng.myi18n.api.dto.inner.TransformResultDTO;

public interface ITransformCase {

    TransformResultDTO transform(TransformCommandDTO command);

    LocaleResolveResultDTO resolveLocale(String explicitLocale, String userLocale, String cookieLocale,
                                         String acceptLanguage, String legacyLanguage, String routeDefaultLocale);
}
