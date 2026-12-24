package vip.changpeng.myi18n.cases.runtime.impl;

import org.springframework.stereotype.Component;
import vip.changpeng.myi18n.api.dto.inner.MissingKeyReportDTO;
import vip.changpeng.myi18n.cases.runtime.IMissingKeyCollector;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

@Component
public class MissingKeyCollectorImpl implements IMissingKeyCollector {

    private final ConcurrentHashMap<String, LongAdder> counters = new ConcurrentHashMap<>();

    @Override
    public void record(List<String> encodedMissingKeys) {
        if (encodedMissingKeys == null) {
            return;
        }
        for (String encoded : encodedMissingKeys) {
            if (encoded == null || encoded.isBlank()) {
                continue;
            }
            counters.computeIfAbsent(encoded, k -> new LongAdder()).increment();
        }
    }

    @Override
    public List<MissingKeyReportDTO> snapshot() {
        List<MissingKeyReportDTO> result = new ArrayList<>();
        for (Map.Entry<String, LongAdder> entry : counters.entrySet()) {
            String[] parts = entry.getKey().split("\\|", 3);
            if (parts.length != 3) {
                continue;
            }
            long count = entry.getValue().sum();
            if (count <= 0) {
                continue;
            }
            result.add(MissingKeyReportDTO.builder()
                    .namespace(parts[0])
                    .key(parts[1])
                    .locale(parts[2])
                    .count(count)
                    .build());
        }
        return result;
    }

    @Override
    public void ack(List<MissingKeyReportDTO> sent) {
        if (sent == null) {
            return;
        }
        for (MissingKeyReportDTO item : sent) {
            String key = item.getNamespace() + "|" + item.getKey() + "|" + item.getLocale();
            counters.computeIfPresent(key, (k, adder) -> {
                adder.add(-item.getCount());
                return adder.sum() > 0 ? adder : null;
            });
        }
    }
}
