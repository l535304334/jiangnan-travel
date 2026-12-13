package com.jiangnan.travel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.jiangnan.travel.entity.BusLine;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.stereotype.Repository;

@Mapper
@Repository
public interface BusLineMapper extends BaseMapper<BusLine> {
    default BusLine selectForUpdate(Long id) {
        return selectOne(new LambdaQueryWrapper<BusLine>().eq(BusLine::getId, id).last("FOR UPDATE"));
    }
}
