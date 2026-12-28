-- Stable adapter key maps runtime adapters to the source-rights registry.
ALTER TABLE catalog_sources
    ADD COLUMN source_key VARCHAR(120);

ALTER TABLE catalog_sources
    ADD CONSTRAINT ck_catalog_sources_source_key
    CHECK (source_key IS NULL OR source_key ~ '^[a-z0-9][a-z0-9._-]{1,119}$');

CREATE UNIQUE INDEX uq_catalog_sources_source_key
    ON catalog_sources (source_key)
    WHERE source_key IS NOT NULL;

COMMENT ON COLUMN catalog_sources.source_key IS
    'Stable lowercase key exposed by the corresponding OfferSourceAdapter; null until a source adapter is explicitly onboarded.';
