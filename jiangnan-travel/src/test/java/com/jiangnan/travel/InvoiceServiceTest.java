package com.jiangnan.travel;

import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.entity.Invoice;
import com.jiangnan.travel.entity.Order;
import com.jiangnan.travel.enums.OrderStatus;
import com.jiangnan.travel.mapper.InvoiceMapper;
import com.jiangnan.travel.mapper.OrderMapper;
import com.jiangnan.travel.service.InvoiceService;
import com.jiangnan.travel.vo.InvoiceVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(properties = "jiangnan.websocket.enabled=false")
@Transactional
class InvoiceServiceTest {

    private static final long HISTORICAL_USER_ID = Long.MAX_VALUE - 1;
    private static final BigDecimal INVOICE_AMOUNT = new BigDecimal("36.00");

    @Autowired
    private InvoiceService invoiceService;

    @Autowired
    private InvoiceMapper invoiceMapper;

    @Autowired
    private OrderMapper orderMapper;

    private Order order;
    private Invoice invoice;

    @BeforeEach
    void seedHistoricalInvoice() {
        order = new Order();
        order.setOrderNo("TEST-" + UUID.randomUUID().toString().substring(0, 23));
        order.setUserId(HISTORICAL_USER_ID);
        order.setStartAddress("测试起点");
        order.setEndAddress("测试终点");
        order.setFinalPrice(INVOICE_AMOUNT);
        order.setStatus(OrderStatus.COMPLETED.getCode());
        order.setEndTime(LocalDateTime.now().minusDays(1));
        orderMapper.insert(order);

        invoice = new Invoice();
        invoice.setUserId(HISTORICAL_USER_ID);
        invoice.setOrderId(order.getId());
        invoice.setTitle("历史发票测试单位");
        invoice.setAmount(INVOICE_AMOUNT);
        invoice.setStatus(0);
        invoiceMapper.insert(invoice);
    }

    @Test
    void historicalInvoiceCanBeReadAndListedByItsOwner() {
        InvoiceVO detail = invoiceService.getById(invoice.getId(), HISTORICAL_USER_ID);

        assertThat(detail.getTitle()).isEqualTo("历史发票测试单位");
        assertThat(detail.getOrderNo()).isEqualTo(order.getOrderNo());
        assertThat(detail.getAmount()).isEqualByComparingTo(INVOICE_AMOUNT);
        assertThat(invoiceService.listByUser(HISTORICAL_USER_ID))
                .extracting(InvoiceVO::getId).contains(invoice.getId());
    }

    @Test
    void historicalInvoiceCannotBeReadOrCancelledByAnotherUser() {
        long anotherUserId = HISTORICAL_USER_ID - 1;
        BusinessException readFailure = assertThrows(BusinessException.class,
                () -> invoiceService.getById(invoice.getId(), anotherUserId));
        BusinessException cancelFailure = assertThrows(BusinessException.class,
                () -> invoiceService.cancel(invoice.getId(), anotherUserId));

        assertThat(readFailure.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode());
        assertThat(cancelFailure.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode());
        assertThat(invoiceMapper.selectById(invoice.getId()).getStatus()).isZero();
    }

    @Test
    void pendingHistoricalInvoiceCanBeCancelled() {
        invoiceService.cancel(invoice.getId(), HISTORICAL_USER_ID);

        assertThat(invoiceService.getById(invoice.getId(), HISTORICAL_USER_ID).getStatus()).isEqualTo(2);
    }

    @Test
    void pendingHistoricalInvoiceCanStillBeIssued() {
        InvoiceVO issued = invoiceService.issue(invoice.getId());

        assertThat(issued.getStatus()).isEqualTo(1);
        assertThat(issued.getInvoiceNo()).matches("INV\\d{18}");
        assertThat(invoiceService.getById(invoice.getId(), HISTORICAL_USER_ID).getInvoiceNo())
                .isEqualTo(issued.getInvoiceNo());
    }
}
