package com.jiangnan.travel.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalTime;

public record BusScheduleRequest(
        @NotNull @Min(1) Long lineId,
        @NotNull LocalTime departTime,
        @NotNull LocalTime arriveTime,
        @NotNull @Min(1) @Max(200) Integer ticketCount,
        @NotNull @Min(0) @Max(1) Integer status
) {}
