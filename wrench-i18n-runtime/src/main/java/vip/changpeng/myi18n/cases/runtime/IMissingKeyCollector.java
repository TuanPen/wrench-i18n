package vip.changpeng.myi18n.cases.runtime;

import vip.changpeng.myi18n.api.dto.inner.MissingKeyReportDTO;

import java.util.List;

/**
 * 数据面缺失词条聚合器：内存累计，定时上报控制面。
 */
public interface IMissingKeyCollector {

    void record(List<String> encodedMissingKeys);

    List<MissingKeyReportDTO> snapshot();

    void ack(List<MissingKeyReportDTO> sent);
}
