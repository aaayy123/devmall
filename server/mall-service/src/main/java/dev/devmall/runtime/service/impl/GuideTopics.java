package dev.devmall.runtime.service.impl;

import java.util.Set;
import java.util.regex.Pattern;

final class GuideTopics {
    static final Set<String> ALL = Set.of("RETURN", "SHIPPING", "INVOICE", "PAYMENT", "ARRIVAL", "REVIEW");
    private static final Pattern ORDER_NUMBER = Pattern.compile("[0-9]{12,19}");
    private static final Pattern PERSONAL = Pattern.compile("我的订单|订单号|我的退款|售后进度|申请进度|退款进度|发货了吗|发货了没|物流到哪");
    private static final Pattern RULE = Pattern.compile("如何|怎么|规则|说明|政策|条件|流程|多久|几天|期限|支持|可以|能否|费用|方式|时间|指南|什么时候|能不能");

    private GuideTopics() {}

    static String classify(String text) {
        // In a handoff, only the customer's question is an intent signal. The quoted reply may be outdated.
        String prefix = "请帮忙处理我的问题「";
        int quote = text.indexOf("」\n购物助手答复「");
        if (text.startsWith(prefix) && quote >= prefix.length()) text = text.substring(prefix.length(), quote);
        if (ORDER_NUMBER.matcher(text).find() || PERSONAL.matcher(text).find()) return null;
        if (text.contains("发票") || text.contains("开票")) return "INVOICE";
        if (text.contains("运费") || text.contains("包邮") || text.contains("配送范围")) return "SHIPPING";
        if (text.contains("退换") || text.contains("退货政策")) return "RETURN";
        if (text.contains("到货提醒") || text.contains("补货通知")) return "ARRIVAL";
        if (!RULE.matcher(text).find()) return null;
        if (text.matches("(?s).*(退货|退款|售后|换货).*")) return "RETURN";
        if (text.matches("(?s).*(配送|物流|快递|发货).*")) return "SHIPPING";
        if (text.matches("(?s).*(支付|付款).*")) return "PAYMENT";
        if (text.matches("(?s).*(评价|评论|打分).*")) return "REVIEW";
        return null;
    }
}
