package vip.changpeng.myi18n.domain.runtime.model.valobj;

/**
 * 转换判定结果常量（与数据面协议 v1 一致）。
 */
public final class VerdictVO {

    public static final String HIT = "hit";
    public static final String MISS = "miss";
    public static final String SKIP = "skip";
    public static final String DEGRADED = "degraded";

    private VerdictVO() {
    }
}
