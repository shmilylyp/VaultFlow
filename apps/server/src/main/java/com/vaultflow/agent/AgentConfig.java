package com.vaultflow.agent;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 自定义 Agent 工作流配置（第 12 周）。 */
@Data
@TableName("t_agent_config")
public class AgentConfig {
    private String id;
    @TableField("user_id")
    private String userId;
    private String name;
    @TableField("system_prompt")
    private String systemPrompt;
    private String scene;
    @TableField("auto_tag")
    private Boolean autoTag;
    @TableField("weekly_report")
    private Boolean weeklyReport;
    @TableField("weekly_cron")
    private String weeklyCron;
    private Boolean enabled;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
