package vip.changpeng.myi18n.domain.release.adapter.repository;

import vip.changpeng.myi18n.domain.release.model.aggregate.ActivePointerAggregate;

import java.util.Optional;

public interface IActivePointerRepository {

    Optional<ActivePointerAggregate> find(String scope);

    /** 仅当当前 activeVersion 等于期望值时切换，返回是否成功 */
    boolean compareAndSet(String scope, long expectedActiveVersion, long newActiveVersion, String operator);

    boolean setEmergency(String scope, boolean disabled, String reason, java.time.LocalDateTime until, String operator);
}
