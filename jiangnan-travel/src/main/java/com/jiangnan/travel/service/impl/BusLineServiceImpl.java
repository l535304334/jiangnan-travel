package com.jiangnan.travel.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jiangnan.travel.common.BusinessException;
import com.jiangnan.travel.common.ErrorCode;
import com.jiangnan.travel.dto.BusScheduleRequest;
import com.jiangnan.travel.entity.BusLine;
import com.jiangnan.travel.entity.BusSchedule;
import com.jiangnan.travel.entity.BusReservation;
import com.jiangnan.travel.mapper.BusLineMapper;
import com.jiangnan.travel.mapper.BusScheduleMapper;
import com.jiangnan.travel.mapper.BusReservationMapper;
import com.jiangnan.travel.service.BusLineService;
import com.jiangnan.travel.service.NotificationService;
import com.jiangnan.travel.vo.BusLineVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class BusLineServiceImpl implements BusLineService {

    private final BusLineMapper busLineMapper;
    private final BusScheduleMapper busScheduleMapper;
    private final BusReservationMapper reservations;
    private final NotificationService notificationService;

    @Override
    public List<BusLineVO> listLines(String startCity, String endCity) {
        LambdaQueryWrapper<BusLine> wrapper = new LambdaQueryWrapper<BusLine>()
                .eq(BusLine::getStatus, 1)
                .orderByAsc(BusLine::getId);

        if (startCity != null && !startCity.isEmpty()) {
            wrapper.eq(BusLine::getStartCity, startCity);
        }
        if (endCity != null && !endCity.isEmpty()) {
            wrapper.eq(BusLine::getEndCity, endCity);
        }

        return busLineMapper.selectList(wrapper).stream()
                .map(this::toVOWithoutSchedules)
                .collect(Collectors.toList());
    }

    @Override
    public BusLineVO getLineDetail(Long lineId, Long userId) {
        BusLine line = busLineMapper.selectById(lineId);
        if (line == null || line.getStatus() == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "班线不存在");
        }

        List<BusSchedule> schedules = busScheduleMapper.selectList(
                new LambdaQueryWrapper<BusSchedule>()
                        .eq(BusSchedule::getLineId, lineId)
                        .eq(BusSchedule::getStatus, 1)
                        .orderByAsc(BusSchedule::getDepartTime));

        java.util.Map<Long, Long> reserved = userId == null || schedules.isEmpty() ? java.util.Map.of()
                : reservations.selectList(new LambdaQueryWrapper<BusReservation>()
                        .eq(BusReservation::getUserId, userId)
                        .in(BusReservation::getScheduleId, schedules.stream().map(BusSchedule::getId).toList()))
                    .stream().collect(Collectors.toMap(BusReservation::getScheduleId, BusReservation::getId));
        List<BusLineVO.ScheduleVO> scheduleVOs = schedules.stream()
                .map(s -> BusLineVO.ScheduleVO.builder()
                        .id(s.getId())
                        .reservationId(reserved.get(s.getId()))
                        .departTime(s.getDepartTime().toString())
                        .arriveTime(s.getArriveTime().toString())
                        .ticketCount(s.getTicketCount())
                        .remaining(s.getRemaining())
                        .status(s.getStatus())
                        .build())
                .collect(Collectors.toList());

        BusLineVO vo = toVOWithoutSchedules(line);
        vo.setSchedules(scheduleVOs);
        return vo;
    }

    @Override
    public List<BusLineVO.ReservationVO> reservations(Long userId) {
        return reservations.recentForUser(userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BusLineVO.ScheduleVO reserve(Long scheduleId, Long userId) {
        BusSchedule schedule = busScheduleMapper.selectForUpdate(scheduleId);
        if (schedule == null) throw new BusinessException(ErrorCode.NOT_FOUND, "班次不存在");
        BusLine line = busLineMapper.selectForUpdate(schedule.getLineId());
        BusReservation reservation = reservations.selectOne(new LambdaQueryWrapper<BusReservation>()
                .eq(BusReservation::getScheduleId, scheduleId).eq(BusReservation::getUserId, userId));
        if (reservation == null) {
            if (line == null || !Integer.valueOf(1).equals(line.getStatus())
                    || !Integer.valueOf(1).equals(schedule.getStatus())) {
                throw new BusinessException(ErrorCode.NOT_FOUND, "班次不可预订");
            }
            if (schedule.getRemaining() == null || schedule.getRemaining() <= 0) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "该班次已无可预订座位");
            }
            schedule.setRemaining(schedule.getRemaining() - 1);
            busScheduleMapper.updateById(schedule);

            reservation = new BusReservation();
            reservation.setScheduleId(scheduleId);
            reservation.setUserId(userId);
            reservations.insert(reservation);

            notificationService.create(userId, "BUS_RESERVED", "班次预订成功",
                    line.getLineName() + " " + schedule.getDepartTime() + " 班次已预订", scheduleId);
        }
        return BusLineVO.ScheduleVO.builder()
                .id(scheduleId)
                .reservationId(reservation.getId())
                .departTime(schedule.getDepartTime().toString())
                .arriveTime(schedule.getArriveTime().toString())
                .ticketCount(schedule.getTicketCount())
                .remaining(schedule.getRemaining())
                .status(schedule.getStatus())
                .build();
    }

    @Override
    public Page<BusLine> adminList(Integer page, Integer size) {
        Page<BusLine> pageParam = new Page<>(page != null ? page : 1, size != null ? size : 10);
        return busLineMapper.selectPage(pageParam,
                new LambdaQueryWrapper<BusLine>()
                        .orderByDesc(BusLine::getCreateTime));
    }

    @Override
    public void adminSave(BusLine line) {
        line.setId(null);
        busLineMapper.insert(line);
    }

    @Override
    @Transactional
    public void adminUpdate(BusLine line) {
        BusLine current = busLineMapper.selectForUpdate(line.getId());
        if (current == null) throw new BusinessException(ErrorCode.NOT_FOUND, "班线不存在");
        boolean routeChanged = !java.util.Objects.equals(current.getLineName(), line.getLineName())
                || !java.util.Objects.equals(current.getStartCity(), line.getStartCity())
                || !java.util.Objects.equals(current.getEndCity(), line.getEndCity());
        if (routeChanged && reservations.existsForLine(line.getId())) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已有预订的班线不可改名或更换起终点");
        }
        busLineMapper.updateById(line);
    }

    @Override
    @Transactional
    public void adminDelete(Long id) {
        BusLine line = busLineMapper.selectForUpdate(id);
        if (line == null) throw new BusinessException(ErrorCode.NOT_FOUND, "班线不存在");
        line.setStatus(0);
        busLineMapper.updateById(line);
    }

    @Override
    public List<BusSchedule> adminSchedules(Long lineId) {
        if (busLineMapper.selectById(lineId) == null) throw new BusinessException(ErrorCode.NOT_FOUND, "班线不存在");
        return busScheduleMapper.selectList(new LambdaQueryWrapper<BusSchedule>()
                .eq(BusSchedule::getLineId, lineId).orderByAsc(BusSchedule::getDepartTime));
    }

    @Override
    @Transactional
    public BusSchedule adminSaveSchedule(Long id, BusScheduleRequest request) {
        if (busLineMapper.selectById(request.lineId()) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "班线不存在");
        }

        BusSchedule schedule = id == null ? new BusSchedule() : busScheduleMapper.selectForUpdate(id);
        if (schedule == null || (id != null && !request.lineId().equals(schedule.getLineId()))) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "班次不存在");
        }
        int occupied = id == null ? 0 : Math.max(0, schedule.getTicketCount() - schedule.getRemaining());
        if (occupied > 0 && (!request.departTime().equals(schedule.getDepartTime())
                || !request.arriveTime().equals(schedule.getArriveTime()))) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "已有预订的班次不可修改时刻");
        }
        if (request.ticketCount() < occupied) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "座位总量不可小于已占用座位");
        }
        schedule.setLineId(request.lineId());
        schedule.setDepartTime(request.departTime());
        schedule.setArriveTime(request.arriveTime());
        schedule.setTicketCount(request.ticketCount());
        schedule.setRemaining(request.ticketCount() - occupied);
        schedule.setStatus(request.status());
        if (id == null) busScheduleMapper.insert(schedule);
        else busScheduleMapper.updateById(schedule);
        return schedule;
    }

    @Override
    @Transactional
    public void adminRetireSchedule(Long id) {
        BusSchedule schedule = busScheduleMapper.selectForUpdate(id);
        if (schedule == null) throw new BusinessException(ErrorCode.NOT_FOUND, "班次不存在");
        schedule.setStatus(0);
        busScheduleMapper.updateById(schedule);
    }

    private BusLineVO toVOWithoutSchedules(BusLine line) {
        String typeName = switch (line.getBusType() != null ? line.getBusType() : "regular") {
            case "express" -> "快线";
            case "商务" -> "商务车";
            default -> "豪华大巴";
        };
        return BusLineVO.builder()
                .id(line.getId())
                .lineName(line.getLineName())
                .startCity(line.getStartCity())
                .endCity(line.getEndCity())
                .busType(line.getBusType())
                .busTypeName(typeName)
                .duration(line.getDuration())
                .price(line.getPrice())
                .distance(line.getDistance())
                .status(line.getStatus())
                .build();
    }
}
