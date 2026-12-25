package com.vaultflow.sync;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SyncConflictMapper extends BaseMapper<SyncConflict> {
}
