package com.opeshealth.platform.application.push;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Port: platform.push_device. Every call is scoped to (tenant, actor) and runs in a tenant-bound transaction (forced RLS). */
public interface PushDeviceRepository {
    record Device(String actorId, String deviceId, String platform, String pushToken, String appVersion, Instant registeredAt, Instant updatedAt, long version) {}

    Optional<Device> find(String tenantId, String actorId, String deviceId);
    void insert(String tenantId, Device d);
    boolean update(String tenantId, Device d, long expectedVersion);
    boolean delete(String tenantId, String actorId, String deviceId);
    List<Device> list(String tenantId, String actorId);
    /** Removes every registration holding this token in the tenant (provider said DeviceNotRegistered). */
    int deleteByToken(String tenantId, String pushToken);
    /** S-10: a push token / device id belongs to ONE user at a time. Removes other actors' rows for this device id or token in the tenant. */
    int releaseFromOtherActors(String tenantId, String actorId, String deviceId, String pushToken);

    /** Tenant push alerting setting (platform.push_alert_setting): whether EMERGENCY pushes may use the iOS critical interruption level. Default: none (off). */
    record AlertSetting(boolean iosCriticalAlerts, String updatedBy, Instant updatedAt, long version) {}
    default Optional<AlertSetting> alertSetting(String tenantId) { return Optional.empty(); }
    default void insertAlertSetting(String tenantId, AlertSetting s) { throw new UnsupportedOperationException(); }
    default boolean updateAlertSetting(String tenantId, AlertSetting s, long expectedVersion) { throw new UnsupportedOperationException(); }
    /** True only when the tenant switched iOS critical alerts on (the build entitlement is checked by the adapter). */
    default boolean iosCriticalAlertsEnabled(String tenantId) { return alertSetting(tenantId).map(AlertSetting::iosCriticalAlerts).orElse(false); }
}
