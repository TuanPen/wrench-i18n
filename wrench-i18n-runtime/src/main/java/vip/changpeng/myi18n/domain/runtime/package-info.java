/**
 * runtime 领域：热路径。语言协商（LocaleResolveService）、规则判定（RuleDecisionService）、
 * 转换管线（Admission → MarkerScan → Render → Mapping → Format → Rewrite，责任链）、
 * 快照只读聚合（CompiledSnapshotAggregate）与快照同步（SnapshotManageService）。
 * <p>只依赖共享内核与领域接口，不引入仓储/事务/ORM/Web；请求内只访问内存索引与本地缓存。
 */
package vip.changpeng.myi18n.domain.runtime;
