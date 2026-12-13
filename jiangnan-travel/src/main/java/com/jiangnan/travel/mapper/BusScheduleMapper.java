package com.jiangnan.travel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiangnan.travel.entity.BusSchedule;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.stereotype.Repository;

@Mapper
@Repository
public interface BusScheduleMapper extends BaseMapper<BusSchedule> {
    default BusSchedule selectForUpdate(Long id) {
        return selectOne(new LambdaQueryWrapper<BusSchedule>().eq(BusSchedule::getId, id).last("FOR UPDATE"));
    }
}
