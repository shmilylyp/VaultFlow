package com.vaultflow.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/** 定时周报调度（第 12 周）：每周一 09:00 扫描启用 weekly_report 的用户并生成周报。 */
@Component
public class WeeklyReportScheduler {

    private static final Logger log = LoggerFactory.getLogger(WeeklyReportScheduler.class);

    private final AgentConfigMapper agentMapper;
    private final AgentService agentService;

    public WeeklyReportScheduler(AgentConfigMapper agentMapper, AgentService agentService) {
        this.agentMapper = agentMapper;
        this.agentService = agentService;
    }

    @Scheduled(cron = "${app.agent.weekly-cron:0 0 9 * * MON}")
    public void generateWeeklyReports() {
        List<AgentConfig> configs = agentMapper.selectList(new LambdaQueryWrapper<AgentConfig>()
                .eq(AgentConfig::getWeeklyReport, true)
                .eq(AgentConfig::getEnabled, true));
        java.util.Set<String> users = new java.util.HashSet<>();
        for (AgentConfig c : configs) users.add(c.getUserId());
        for (String userId : users) {
            try {
                agentService.generateWeeklyReport(userId);
            } catch (Exception e) {
                log.warn("用户 {} 周报生成失败：{}", userId, e.getMessage());
            }
        }
    }
}
