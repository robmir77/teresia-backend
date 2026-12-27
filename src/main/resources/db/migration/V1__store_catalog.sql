CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE catalog_sources (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    owner_name VARCHAR(200) NOT NULL,
    access_mode VARCHAR(40) NOT NULL,
    terms_reference TEXT,
    rights_status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    verified_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_catalog_sources_rights CHECK (rights_status IN ('PENDING', 'APPROVED', 'REJECTED', 'EXPIRED'))
);

CREATE TABLE retailers (
    id UUID PRIMARY KEY,
    brand_key VARCHAR(80) NOT NULL UNIQUE,
    name VARCHAR(160) NOT NULL,
    website TEXT,
    logo_url TEXT,
    logo_rights_reference TEXT,
    logo_rights_status VARCHAR(24) NOT NULL DEFAULT 'NOT_AVAILABLE',
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_retailers_logo_rights CHECK (
        logo_rights_status IN ('VERIFIED', 'NOT_AVAILABLE', 'PENDING')
    ),
    CONSTRAINT ck_retailers_logo_authorized CHECK (
        logo_url IS NULL OR (logo_rights_status = 'VERIFIED' AND logo_rights_reference IS NOT NULL)
    ),
    CONSTRAINT ck_retailers_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE TABLE retail_operators (
    id UUID PRIMARY KEY,
    legal_name VARCHAR(220) NOT NULL,
    website TEXT,
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_retail_operators_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE TABLE stores (
    id UUID PRIMARY KEY,
    retailer_id UUID NOT NULL REFERENCES retailers(id),
    operator_id UUID REFERENCES retail_operators(id),
    source_id UUID NOT NULL REFERENCES catalog_sources(id),
    source_ref VARCHAR(200) NOT NULL,
    operator_name VARCHAR(200),
    name VARCHAR(200) NOT NULL,
    address_line VARCHAR(240) NOT NULL,
    postal_code VARCHAR(12),
    municipality VARCHAR(120) NOT NULL,
    province VARCHAR(80),
    region VARCHAR(100),
    country_code CHAR(2) NOT NULL DEFAULT 'IT',
    latitude DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    location geography(Point, 4326) NOT NULL,
    location_verified_at TIMESTAMPTZ NOT NULL,
    coordinate_accuracy_meters DOUBLE PRECISION,
    phone VARCHAR(40),
    website TEXT,
    image_url TEXT,
    image_rights_reference TEXT,
    image_rights_status VARCHAR(24) NOT NULL DEFAULT 'NOT_AVAILABLE',
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING_VERIFICATION',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_stores_source_ref UNIQUE (source_id, source_ref),
    CONSTRAINT ck_stores_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_stores_longitude CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT ck_stores_accuracy CHECK (coordinate_accuracy_meters IS NULL OR coordinate_accuracy_meters >= 0),
    CONSTRAINT ck_stores_country CHECK (country_code ~ '^[A-Z]{2}$'),
    CONSTRAINT ck_stores_image_rights CHECK (image_rights_status IN ('VERIFIED', 'NOT_AVAILABLE', 'PENDING')),
    CONSTRAINT ck_stores_image_authorized CHECK (
        image_url IS NULL OR (image_rights_status = 'VERIFIED' AND image_rights_reference IS NOT NULL)
    ),
    CONSTRAINT ck_stores_status CHECK (
        status IN ('ACTIVE', 'TEMPORARILY_CLOSED', 'PERMANENTLY_CLOSED', 'PENDING_VERIFICATION')
    )
);

CREATE OR REPLACE FUNCTION teresia_store_sync_location()
RETURNS TRIGGER AS $$
BEGIN
    NEW.location := ST_SetSRID(ST_MakePoint(NEW.longitude, NEW.latitude), 4326)::geography;
    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_stores_sync_location
BEFORE INSERT OR UPDATE OF latitude, longitude ON stores
FOR EACH ROW EXECUTE FUNCTION teresia_store_sync_location();

CREATE INDEX idx_stores_location_gist ON stores USING GIST (location);
CREATE INDEX idx_stores_retailer_status ON stores (retailer_id, status);
CREATE INDEX idx_stores_operator ON stores (operator_id);
CREATE INDEX idx_stores_municipality ON stores (municipality);
CREATE INDEX idx_stores_postal_code ON stores (postal_code);
CREATE INDEX idx_stores_status ON stores (status);
