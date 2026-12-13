package com.jiangnan.travel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jiangnan.travel.entity.BusReservation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;
import com.jiangnan.travel.vo.BusLineVO;

import java.util.List;

@Mapper
public interface BusReservationMapper extends BaseMapper<BusReservation> {
    @Select("""
            SELECT EXISTS (
                SELECT 1 FROM t_bus_reservation r JOIN t_bus_schedule s ON s.id = r.schedule_id
                WHERE s.line_id = #{lineId}
            )
            """)
    boolean existsForLine(@Param("lineId") Long lineId);

    @Select("""
            SELECT r.id AS reservationId, s.id AS scheduleId, l.line_name AS lineName,
                   s.depart_time AS departTime, s.arrive_time AS arriveTime,
                   CASE WHEN s.status = 1 AND l.status = 1 THEN 1 ELSE 0 END AS status
            FROM t_bus_reservation r
            JOIN t_bus_schedule s ON s.id = r.schedule_id
            JOIN t_bus_line l ON l.id = s.line_id
            WHERE r.user_id = #{userId}
            ORDER BY r.id DESC LIMIT 100
            """)
    List<BusLineVO.ReservationVO> recentForUser(@Param("userId") Long userId);
}
