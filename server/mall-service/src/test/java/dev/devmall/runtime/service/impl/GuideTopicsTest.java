package dev.devmall.runtime.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import dev.devmall.runtime.common.Fault;
import org.junit.jupiter.api.Test;

class GuideTopicsTest {
    @Test void distinguishesHelpFromPrivateProgress() {
        assertEquals("RETURN", GuideTopics.classify("怎么申请售后？"));
        assertEquals("INVOICE", GuideTopics.classify("买咖啡如何开票？"));
        assertEquals("SHIPPING", GuideTopics.classify("配送范围是哪里"));
        assertEquals("ARRIVAL", GuideTopics.classify("到货提醒"));
        assertEquals("REVIEW", GuideTopics.classify("怎么评价？"));
        assertEquals("PAYMENT", GuideTopics.classify("支持哪些付款方式"));
        assertNull(GuideTopics.classify("我的订单什么时候发货"));
        assertNull(GuideTopics.classify("订单123456789012345678如何申请售后"));
        assertNull(GuideTopics.classify("退款进度"));
        assertEquals("INVOICE", GuideTopics.classify("请帮忙处理我的问题「怎么开发票」\n购物助手答复「编号1234567890123」"));
        assertNull(GuideTopics.classify("请帮忙处理我的问题「我的订单」\n购物助手答复「退换说明」"));
        assertFalse(AssistantServiceImpl.canAskModel("推荐商品如何开发票"));
    }

    @Test void rejectsControlCharactersAndWhitespace() {
        assertThrows(Fault.class, () -> GuideServiceImpl.clean("  ", 64));
        assertThrows(Fault.class, () -> GuideServiceImpl.clean("第一行\n第二行", 64));
        assertThrows(Fault.class, () -> GuideServiceImpl.clean("a".repeat(481), 480));
        assertEquals("一\n二", GuideServiceImpl.clean("一\n二", 480));
    }
}
