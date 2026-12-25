package com.vaultflow.ai.metering;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 按用户按日的 AI 资源消耗（Token / OCR 页数 / ASR 秒数）。 */
@Data
@TableName("t_ai_usage_daily")
public class DailyUsage {
    @TableId
    private String id;
    @TableField("user_id")
    private String userId;
    @TableField("stat_date")
    private String statDate;
    @TableField("tokens_in")
    private Long tokensIn = 0L;
    @TableField("tokens_out")
    private Long tokensOut = 0L;
    @TableField("ocr_pages")
    private Integer ocrPages = 0;
    @TableField("asr_seconds")
    private Integer asrSeconds = 0;
    @TableField("call_count")
    private Integer callCount = 0;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
