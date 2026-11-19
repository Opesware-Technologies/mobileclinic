-- S-10 (mobile security audit): one push token / one device id per tenant. A shared ward phone re-registered by user B must stop delivering user A's
-- alerts. Keep only the most recently updated row per token and per device, then enforce uniqueness. The service deletes other actors' rows on register.
DELETE FROM platform.push_device d
 USING platform.push_device n
 WHERE d.tenant_id = n.tenant_id AND d.push_token = n.push_token
   AND (d.updated_at, d.actor_id, d.device_id) < (n.updated_at, n.actor_id, n.device_id);
DELETE FROM platform.push_device d
 USING platform.push_device n
 WHERE d.tenant_id = n.tenant_id AND d.device_id = n.device_id
   AND (d.updated_at, d.actor_id) < (n.updated_at, n.actor_id);
CREATE UNIQUE INDEX push_device_tenant_token_uq ON platform.push_device (tenant_id, push_token);
CREATE UNIQUE INDEX push_device_tenant_device_uq ON platform.push_device (tenant_id, device_id);
