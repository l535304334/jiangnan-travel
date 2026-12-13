package com.jiangnan.travel.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jiangnan.travel.entity.Driver;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.stereotype.Repository;

@Mapper
@Repository
public interface DriverMapper extends BaseMapper<Driver> {

    default Driver tryLockForDispatch(Long id) {
        return selectOne(new LambdaQueryWrapper<Driver>()
                .eq(Driver::getId, id)
                .last("FOR UPDATE SKIP LOCKED"));
    }

    /** 调用方必须已开启事务。 */
    default Driver selectForUpdate(Long id) {
        return selectOne(new LambdaQueryWrapper<Driver>()
                .eq(Driver::getId, id)
                .last("FOR UPDATE"));
    }
}
