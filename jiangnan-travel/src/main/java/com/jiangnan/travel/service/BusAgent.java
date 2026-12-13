package com.jiangnan.travel.service;

import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.vo.BusLineVO;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

@Service
@Slf4j
@RequiredArgsConstructor
public class BusAgent {
    public enum Preference { PRICE, FAST, EARLY }
    public record Query(@NotNull @Pattern(regexp = "[一-龥]{2,12}") String startCity,
                        @NotNull @Pattern(regexp = "[一-龥]{2,12}") String endCity,
                        @NotNull Preference preference) {}
    public record Trip(Long lineId, String departTime, String arriveTime, BigDecimal price,
                       int duration, int remaining) {}
    public record Plan(String mode, String status, Trip trip, List<String> steps) {}

    private final BusLineService lines;
    private final RoutePlanner planner;

    public Plan plan(Query query) {
        if (query.startCity().equals(query.endCity())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择不同的出发和到达城市");
        }
        var routes = lines.listLines(query.startCity(), query.endCity());
        var steps = new ArrayList<String>();
        steps.add("查到 " + routes.size() + " 条直达线路");
        if (routes.isEmpty()) return new Plan("LOCAL", "NO_ROUTE", null, steps);
        if (routes.size() > 30) throw new BusinessException(ErrorCode.BAD_REQUEST, "线路过多，请在班线列表逐条查看");

        var pending = new LinkedHashMap<Integer, BusLineVO>();
        for (int i = 0; i < routes.size(); i++) pending.put(i + 1, routes.get(i));
        String mode = planner.enabled() ? "MODEL" : "LOCAL";
        var history = new StringBuilder(query.preference().name());
        var options = new ArrayList<Trip>();
        int calls = 0;
        while (!pending.isEmpty()) {
            Integer selected = null;
            if ("MODEL".equals(mode) && calls++ < 3) {
                try {
                    var observation = new StringBuilder(history);
                    pending.forEach((n, line) -> observation.append("\nunchecked ").append(n)
                            .append(" price=").append(line.getPrice()).append(" minutes=").append(line.getDuration()));
                    String action = planner.next(observation.toString());
                    if (!"COMPARE".equals(action)) {
                        if (!action.matches("CHECK [1-9][0-9]?")) throw new IllegalArgumentException();
                        selected = Integer.valueOf(action.substring(6));
                        if (!pending.containsKey(selected)) throw new IllegalArgumentException();
                    }
                } catch (RuntimeException ex) {
                    log.warn("班线规划回退，原因类型 {}", ex.getClass().getSimpleName());
                    mode = "FALLBACK";
                    selected = null;
                }
            } else if ("MODEL".equals(mode)) {
                mode = "FALLBACK";
            }
            var targets = selected == null ? List.copyOf(pending.keySet()) : List.of(selected);
            for (int n : targets) {
                var line = lines.getLineDetail(pending.remove(n).getId(), null);
                if (!query.startCity().equals(line.getStartCity()) || !query.endCity().equals(line.getEndCity())) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST, "线路已变更，请重新查询");
                }
                var first = line.getSchedules().stream()
                        .filter(s -> s.getRemaining() != null && s.getRemaining() > 0)
                        .min(Comparator.comparing(BusLineVO.ScheduleVO::getDepartTime));
                int seats = first.map(BusLineVO.ScheduleVO::getRemaining).orElse(0);
                history.append("\nchecked ").append(n).append(" seats=").append(seats);
                steps.add("线路 " + n + " · " + line.getPrice() + " 元 · " + line.getDuration() + " 分钟 · "
                        + first.map(s -> s.getDepartTime() + " 余 " + seats + " 张").orElse("暂无可订班次"));
                first.ifPresent(s -> options.add(new Trip(line.getId(), s.getDepartTime(), s.getArriveTime(),
                        line.getPrice(), line.getDuration(), seats)));
            }
            // 只在剩余线路无法胜出时提前结束。并列时继续比较发车时间。
            if (options.size() == 1 && unbeatable(options.get(0), query.preference(), pending.values())) break;
        }
        Comparator<Trip> order = switch (query.preference()) {
            case PRICE -> Comparator.comparing(Trip::price);
            case FAST -> Comparator.comparingInt(Trip::duration);
            case EARLY -> Comparator.comparing(Trip::departTime);
        };
        Trip best = options.stream().min(order.thenComparing(Trip::departTime).thenComparing(Trip::lineId)).orElse(null);
        return new Plan(mode, best == null ? "NO_SEATS" : "OK", best, steps);
    }

    private boolean unbeatable(Trip trip, Preference preference, Collection<BusLineVO> remaining) {
        return remaining.stream().allMatch(line -> switch (preference) {
            case PRICE -> line.getPrice().compareTo(trip.price()) > 0;
            case FAST -> line.getDuration() > trip.duration();
            case EARLY -> false;
        });
    }
}
