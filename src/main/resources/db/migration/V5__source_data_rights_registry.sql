-- Granular authorization registry. No source or data category is approved by default.
CREATE TABLE source_data_rights (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    source_id UUID NOT NULL REFERENCES catalog_sources(id) ON DELETE RESTRICT,
    retailer_id UUID REFERENCES retailers(id) ON DELETE RESTRICT,
    data_category VARCHAR(40) NOT NULL,
    authorization_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    permitted_operations TEXT[] NOT NULL DEFAULT '{}',
    territory_codes TEXT[] NOT NULL DEFAULT '{}',
    permitted_purposes TEXT[] NOT NULL DEFAULT '{}',
    provider_rights_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    upstream_rights_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    evidence_reference TEXT,
    terms_version VARCHAR(160),
    valid_from TIMESTAMPTZ,
    valid_until TIMESTAMPTZ,
    reviewed_by VARCHAR(160),
    reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_source_data_rights_category CHECK (
        data_category IN ('STORE_CATALOG', 'PRODUCT_CATALOG', 'PRICE', 'PROMOTION',
                          'PRODUCT_IMAGE', 'RETAILER_LOGO', 'STORE_IMAGE')
    ),
    CONSTRAINT ck_source_data_rights_status CHECK (
        authorization_status IN ('PENDING', 'APPROVED', 'REJECTED', 'SUSPENDED', 'EXPIRED')
    ),
    CONSTRAINT ck_source_data_rights_validity CHECK (
        valid_until IS NULL OR valid_from IS NULL OR valid_until > valid_from
    ),
    CONSTRAINT ck_source_data_rights_approval_evidence CHECK (
        authorization_status <> 'APPROVED'
        OR (
            cardinality(permitted_operations) > 0
            AND cardinality(territory_codes) > 0
            AND cardinality(permitted_purposes) > 0
            AND provider_rights_confirmed = TRUE
            AND upstream_rights_confirmed = TRUE
            AND NULLIF(BTRIM(evidence_reference), '') IS NOT NULL
            AND NULLIF(BTRIM(terms_version), '') IS NOT NULL
            AND reviewed_at IS NOT NULL
            AND reviewed_by IS NOT NULL
        )
    )
);

CREATE UNIQUE INDEX uq_source_data_rights_scope
    ON source_data_rights (source_id, COALESCE(retailer_id, '00000000-0000-0000-0000-000000000000'::uuid),
                           data_category, authorization_status)
    WHERE authorization_status IN ('PENDING', 'APPROVED');

CREATE INDEX idx_source_data_rights_lookup
    ON source_data_rights (source_id, data_category, authorization_status);

COMMENT ON TABLE source_data_rights IS
    'Rights evidence by source, retailer scope and data category. APPROVED requires explicit provider and upstream rights confirmation; deny by default.';
