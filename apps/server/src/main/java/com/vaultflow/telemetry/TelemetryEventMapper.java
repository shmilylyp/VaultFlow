package com.vaultflow.telemetry;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TelemetryEventMapper extends BaseMapper<TelemetryEvent> {
}
