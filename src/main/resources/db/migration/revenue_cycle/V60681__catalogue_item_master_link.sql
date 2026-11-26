-- Tenant link from revenue_cycle.catalogue_item to the platform master catalogue (platform.mc_item, platform/V60680).
-- A facility item REFERENCES the master entry; unique per tenant per master item (the anti-duplicate rule for the facility list).
ALTER TABLE revenue_cycle.catalogue_item ADD COLUMN master_item_id varchar(64) REFERENCES platform.mc_item (id);
ALTER TABLE revenue_cycle.catalogue_item ADD COLUMN master_status varchar(16) NOT NULL DEFAULT 'unmatched' CHECK (master_status IN ('linked', 'unmatched', 'pending_review'));
ALTER TABLE revenue_cycle.catalogue_item ADD CONSTRAINT catalogue_item_master_link_ck CHECK ((master_status = 'linked') = (master_item_id IS NOT NULL));
CREATE UNIQUE INDEX catalogue_item_master_uq ON revenue_cycle.catalogue_item (tenant_id, master_item_id) WHERE master_item_id IS NOT NULL;
CREATE INDEX catalogue_item_master_fk_idx ON revenue_cycle.catalogue_item (master_item_id) WHERE master_item_id IS NOT NULL;
