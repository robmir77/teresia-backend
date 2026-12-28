CREATE TABLE store_import_candidates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    source_id UUID NOT NULL REFERENCES catalog_sources(id),
    source_ref VARCHAR(200) NOT NULL,
    source_snapshot_date DATE NOT NULL,
    candidate_type VARCHAR(32) NOT NULL,
    review_status VARCHAR(24) NOT NULL DEFAULT 'PENDING_REVIEW',
    address_line VARCHAR(240) NOT NULL,
    postal_code VARCHAR(12),
    municipality VARCHAR(120) NOT NULL DEFAULT 'Milano',
    ateco_code VARCHAR(160),
    brand_name VARCHAR(200),
    commercial_sector VARCHAR(200),
    sales_area_sqm NUMERIC(10, 2),
    store_type VARCHAR(80),
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    location GEOGRAPHY(Point, 4326),
    data_quality_flags TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    raw_record JSONB NOT NULL,
    imported_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reviewed_at TIMESTAMPTZ,
    review_notes TEXT,
    CONSTRAINT uq_store_import_candidates_source_ref UNIQUE (source_id, source_ref),
    CONSTRAINT ck_store_import_candidate_type CHECK (
        candidate_type IN ('FOOD_SECTOR', 'SUPERMARKET_ATECO', 'MINIMARKET_ATECO')
    ),
    CONSTRAINT ck_store_import_candidate_status CHECK (
        review_status IN ('PENDING_REVIEW', 'ACCEPTED', 'REJECTED', 'DUPLICATE')
    ),
    CONSTRAINT ck_store_import_candidate_coordinates CHECK (
        (latitude IS NULL AND longitude IS NULL)
        OR (
            latitude IS NOT NULL AND longitude IS NOT NULL
            AND latitude BETWEEN -90 AND 90
            AND longitude BETWEEN -180 AND 180
        )
    ),
    CONSTRAINT ck_store_import_candidate_area CHECK (
        sales_area_sqm IS NULL OR sales_area_sqm >= 0
    )
);

CREATE OR REPLACE FUNCTION teresia_candidate_sync_location()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.latitude IS NULL OR NEW.longitude IS NULL THEN
        NEW.location := NULL;
    ELSE
        NEW.location := ST_SetSRID(ST_MakePoint(NEW.longitude, NEW.latitude), 4326)::geography;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_store_import_candidate_sync_location
BEFORE INSERT OR UPDATE OF latitude, longitude ON store_import_candidates
FOR EACH ROW EXECUTE FUNCTION teresia_candidate_sync_location();

CREATE INDEX idx_store_import_candidates_location_gist
    ON store_import_candidates USING GIST (location);
CREATE INDEX idx_store_import_candidates_review
    ON store_import_candidates (review_status, candidate_type);
CREATE INDEX idx_store_import_candidates_source_ref
    ON store_import_candidates (source_id, source_ref);
