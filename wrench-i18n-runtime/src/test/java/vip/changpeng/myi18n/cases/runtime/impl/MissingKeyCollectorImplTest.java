package vip.changpeng.myi18n.cases.runtime.impl;

import org.junit.jupiter.api.Test;
import vip.changpeng.myi18n.api.dto.inner.MissingKeyReportDTO;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MissingKeyCollectorImplTest {

    @Test
    void aggregatesAndAcksCounts() {
        MissingKeyCollectorImpl collector = new MissingKeyCollectorImpl();
        collector.record(List.of("order|order.a.one|en-US", "order|order.a.one|en-US"));
        collector.record(List.of("order|order.a.two|zh-CN"));

        List<MissingKeyReportDTO> snapshot = collector.snapshot();
        assertEquals(2, snapshot.size());

        MissingKeyReportDTO one = snapshot.stream()
                .filter(item -> item.getKey().equals("order.a.one")).findFirst().orElseThrow();
        assertEquals(2, one.getCount());
        assertEquals("en-US", one.getLocale());

        collector.ack(snapshot);
        assertTrue(collector.snapshot().isEmpty());

        collector.record(List.of("order|order.a.one|en-US"));
        List<MissingKeyReportDTO> again = collector.snapshot();
        assertEquals(1, again.size());
        assertEquals(1, again.get(0).getCount());
    }
}
