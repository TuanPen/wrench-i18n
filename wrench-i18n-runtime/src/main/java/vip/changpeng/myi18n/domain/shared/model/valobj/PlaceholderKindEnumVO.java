package vip.changpeng.myi18n.domain.shared.model.valobj;

/**
 * 模板占位符的参数种类。
 * <p>
 * 参数签名跨语言比对时只比较"参数名 + 种类"；复数/选择的类别集合（one/few/many…）因语言而异，不参与比对，
 * 但解析时要求 plural/select/selectordinal 必须含 other 分支。
 */
public enum PlaceholderKindEnumVO {

    /** {name} */
    TEXT,
    /** {name, number[, style]} */
    NUMBER,
    /** {name, date[, style]} */
    DATE,
    /** {name, time[, style]} */
    TIME,
    /** {name, plural, ...} */
    PLURAL,
    /** {name, select, ...} */
    SELECT,
    /** {name, selectordinal, ...} */
    SELECT_ORDINAL
}
