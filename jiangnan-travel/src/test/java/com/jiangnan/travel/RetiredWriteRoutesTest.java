package com.jiangnan.travel;

import com.jiangnan.travel.common.GlobalExceptionHandler;
import com.jiangnan.travel.controller.InvoiceController;
import com.jiangnan.travel.controller.OrderController;
import com.jiangnan.travel.controller.VipController;
import com.jiangnan.travel.service.InvoiceService;
import com.jiangnan.travel.service.OrderService;
import com.jiangnan.travel.service.PricingService;
import com.jiangnan.travel.service.VipService;
import com.jiangnan.travel.vo.InvoiceVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RetiredWriteRoutesTest {

    private final InvoiceService invoiceService = mock(InvoiceService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
                    new OrderController(mock(OrderService.class), mock(PricingService.class)),
                    new VipController(mock(VipService.class)),
                    new InvoiceController(invoiceService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @ParameterizedTest
    @CsvSource({
            "PUT, /api/order/1/pay",
            "POST, /api/vip/purchase",
            "POST, /api/invoice/apply"
    })
    void retiredWriteDoesNotReachAController(String method, String path) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), path)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(result -> assertInstanceOf(
                        org.springframework.web.servlet.NoHandlerFoundException.class, result.getResolvedException()));
    }

    @Test
    void existingInvoiceDetailStillUsesNumericId() throws Exception {
        when(invoiceService.getById(123L, 45L)).thenReturn(InvoiceVO.builder().id(123L).build());
        mvc.perform(get("/api/invoice/123")
                        .principal(new UsernamePasswordAuthenticationToken(45L, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(123));
    }
}
