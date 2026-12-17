package com.vaultflow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.vaultflow.entity.Note;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface NoteMapper extends BaseMapper<Note> {
}
