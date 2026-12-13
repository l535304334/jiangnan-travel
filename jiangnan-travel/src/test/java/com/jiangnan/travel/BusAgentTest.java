package com.jiangnan.travel;

import com.jiangnan.travel.service.BusAgent;
import com.jiangnan.travel.service.BusLineService;
import com.jiangnan.travel.service.RoutePlanner;
import com.jiangnan.travel.vo.BusLineVO;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import com.sun.net.httpserver.HttpServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class BusAgentTest {
    private final BusLineService lines = mock(BusLineService.class);
    private final RoutePlanner model = mock(RoutePlanner.class);
    private final BusAgent agent = new BusAgent(lines, model);
    private final BusAgent.Query query = new BusAgent.Query("南昌", "九江", BusAgent.Preference.PRICE);

    private BusLineVO line(long id, int price, int remaining) {
        return BusLineVO.builder().id(id).lineName("内部标识").price(BigDecimal.valueOf(price))
                .duration(90).startCity("南昌").endCity("九江").status(1)
                .schedules(List.of(BusLineVO.ScheduleVO.builder().id(id).departTime("08:00")
                        .arriveTime("09:30").remaining(remaining).status(1).build())).build();
    }

    private void routes(BusLineVO... routes) {
        when(lines.listLines("南昌", "九江")).thenReturn(List.of(routes));
        for (var route : routes) when(lines.getLineDetail(route.getId(), null)).thenReturn(route);
    }

    @Test
    void afterSoldOutModelSeesOnlyPublicNumbersAndTriesAnotherLine() {
        routes(line(91, 20, 0), line(92, 30, 3));
        when(model.enabled()).thenReturn(true);
        when(model.next(anyString())).thenReturn("CHECK 1", "CHECK 2");
        var result = agent.plan(query);
        assertThat(result.mode()).isEqualTo("MODEL");
        assertThat(result.trip().remaining()).isEqualTo(3);
        assertThat(result.trip().price()).isEqualByComparingTo("30");
        verify(model).next(argThat(s -> s.contains("seats=0") && !s.contains("内部标识")));
        verify(lines, never()).reserve(any(), any());
    }

    @Test
    void invalidActionCannotInvokeWriteOrHideACheaperRoute() {
        routes(line(91, 30, 2), line(92, 20, 1));
        when(model.enabled()).thenReturn(true);
        when(model.next(anyString())).thenReturn("CHECK 1", "RESERVE 91");
        var result = agent.plan(query);
        assertThat(result.mode()).isEqualTo("FALLBACK");
        assertThat(result.trip().lineId()).isEqualTo(92L);
        verify(lines, never()).reserve(any(), any());
    }

    @Test
    void noMatchAndNoSeatsAreDifferent() {
        assertThat(agent.plan(query).status()).isEqualTo("NO_ROUTE");
        routes(line(1, 20, 0));
        assertThat(agent.plan(query).status()).isEqualTo("NO_SEATS");
        verify(model, never()).next(anyString());
    }

    @Test
    void sdkUsesOnlyTheProvidedObservation() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var body = new AtomicReference<String>();
        server.createContext("/v1/chat/completions", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] reply = """
                    {"id":"mock","created":1,"model":"local","object":"chat.completion",
                     "choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant","content":"CHECK 1"}}]}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, reply.length);
            try (var output = exchange.getResponseBody()) { output.write(reply); }
        });
        server.start();
        try {
            var local = new RoutePlanner("fixture", "http://127.0.0.1:" + server.getAddress().getPort() + "/v1", "local");
            routes(line(91, 15, 2), line(92, 35, 4));
            assertThat(new BusAgent(lines, local).plan(query).mode()).isEqualTo("MODEL");
            assertThat(body.get()).contains("price=15").doesNotContain("内部标识", "南昌", "九江", "fixture");
            verify(lines, never()).getLineDetail(92L, null);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void budgetIsEnforcedAndDuplicateToolCallsFallBack() {
        routes(line(1, 10, 0), line(2, 15, 0), line(3, 18, 0), line(4, 20, 1));
        when(model.enabled()).thenReturn(true);
        when(model.next(anyString())).thenReturn("CHECK 1", "CHECK 2", "CHECK 3");
        assertThat(agent.plan(query).trip().lineId()).isEqualTo(4L);
        verify(model, times(3)).next(anyString());
        when(model.next(anyString())).thenReturn("CHECK 1");
        assertThat(agent.plan(query).mode()).isEqualTo("FALLBACK");
    }

    @Test
    void providerFailureStillReturnsVerifiedSeats() {
        routes(line(1, 20, 4));
        when(model.enabled()).thenReturn(true);
        when(model.next(anyString())).thenThrow(new IllegalStateException());
        var result = agent.plan(query);
        assertThat(result.mode()).isEqualTo("FALLBACK");
        assertThat(result.trip().remaining()).isEqualTo(4);
    }
}
