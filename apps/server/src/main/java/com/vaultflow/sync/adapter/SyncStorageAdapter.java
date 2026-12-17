package com.vaultflow.sync.adapter;

import com.vaultflow.sync.SyncDto;

import java.util.List;

/** 可插拔远端存储适配器：S3 兼容存储、GitHub API 等实现均遵循此抽象。 */
public interface SyncStorageAdapter {

    String providerType();

    /** 校验远端连通性与凭据有效性。 */
    boolean testConnection();

    /** 按游标拉取增量变更。 */
    SyncDto.PullResult pullChanges(String userId, String cursor);

    /** 推送增量变更，返回新的游标。 */
    SyncDto.PushResult pushChanges(String userId, List<SyncDto.Change> changes);
}
