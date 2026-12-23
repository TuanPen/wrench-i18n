/**
 * 触发层：HTTP Controller 与 Job。只做参数绑定、校验、调用 Case、封装响应，不含业务逻辑。
 * <p>包边界（两个启动壳的扫描边界）：
 * <ul>
 *   <li>http.admin / http.distribution / http.proxy、job 的清理任务 → 控制面 / 代理壳（按模块划分）</li>
 *   <li>http.inner、job 的快照轮询任务 → 数据面</li>
 * </ul>
 * 代理入口 {@code http.proxy} 仅在 sidecar-app 中启用。
 */
package vip.changpeng.myi18n.trigger;
