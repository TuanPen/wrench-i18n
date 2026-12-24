package vip.changpeng.myi18n.domain.runtime.adapter.port;

import vip.changpeng.myi18n.domain.runtime.model.valobj.BodyRewriteResultVO;
import vip.changpeng.myi18n.domain.runtime.model.valobj.RewriteValueVO;

/**
 * 请求体编解码端口：JSON 按 token 级遍历并保真（数字/null/字段顺序不变），文本按单值处理。
 */
public interface IBodyCodecPort {

    BodyRewriteResultVO rewrite(byte[] body, boolean plainText, IValueRewriteHandler handler);

    interface IValueRewriteHandler {
        RewriteValueVO rewrite(String path, String value);
    }
}
