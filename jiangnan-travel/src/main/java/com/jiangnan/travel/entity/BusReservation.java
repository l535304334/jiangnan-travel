package com.jiangnan.travel.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("t_bus_reservation")
public class BusReservation {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long scheduleId;
    private Long userId;
}
