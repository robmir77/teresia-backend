-- Canonical product identity catalogue only. Promotional prices/offers remain transient (ADR-008).
CREATE OR REPLACE FUNCTION teresia_gtin_is_valid(gtin_value VARCHAR)
RETURNS BOOLEAN
LANGUAGE plpgsql
IMMUTABLE
STRICT
AS $$
DECLARE
    normalized TEXT := regexp_replace(gtin_value, '[[:space:]-]', '', 'g');
    idx INTEGER;
    weight INTEGER := 3;
    total INTEGER := 0;
    expected_digit INTEGER;
BEGIN
    IF normalized !~ '^([0-9]{8}|[0-9]{12,14})$' THEN
        RETURN FALSE;
    END IF;

    idx := length(normalized) - 1;
    WHILE idx > 0 LOOP
        total := total + substring(normalized FROM idx FOR 1)::INTEGER * weight;
        weight := CASE WHEN weight = 3 THEN 1 ELSE 3 END;
        idx := idx - 1;
    END LOOP;

    expected_digit := (10 - (total % 10)) % 10;
    RETURN expected_digit = substring(normalized FROM length(normalized) FOR 1)::INTEGER;
END;
$$;

CREATE TABLE products (
    id UUID PRIMARY KEY,
    canonical_name VARCHAR(240) NOT NULL,
    normalized_name VARCHAR(240) NOT NULL,
    brand VARCHAR(160),
    normalized_brand VARCHAR(160),
    variant VARCHAR(160),
    package_quantity NUMERIC(14, 3),
    package_unit VARCHAR(16),
    country_code CHAR(2) NOT NULL DEFAULT 'IT',
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING_REVIEW',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_products_name CHECK (length(btrim(canonical_name)) > 0),
    CONSTRAINT ck_products_normalized_name CHECK (length(btrim(normalized_name)) > 0),
    CONSTRAINT ck_products_package CHECK (
        (package_quantity IS NULL AND package_unit IS NULL)
        OR (package_quantity > 0 AND package_unit IS NOT NULL AND length(btrim(package_unit)) > 0)
    ),
    CONSTRAINT ck_products_country CHECK (country_code ~ '^[A-Z]{2}$'),
    CONSTRAINT ck_products_status CHECK (status IN ('PENDING_REVIEW', 'ACTIVE', 'MERGED', 'RETIRED'))
);

CREATE INDEX idx_products_normalized_identity
    ON products (normalized_name, normalized_brand, package_quantity, package_unit);
CREATE INDEX idx_products_status
    ON products (status);

CREATE TABLE product_identifiers (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    identifier_type VARCHAR(16) NOT NULL DEFAULT 'GTIN',
    identifier_value VARCHAR(14) NOT NULL,
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ck_product_identifier_type CHECK (identifier_type = 'GTIN'),
    CONSTRAINT ck_product_identifier_format CHECK (
        identifier_value ~ '^([0-9]{8}|[0-9]{12,14})$'
        AND teresia_gtin_is_valid(identifier_value)
    ),
    CONSTRAINT uq_product_identifier UNIQUE (identifier_type, identifier_value)
);

CREATE UNIQUE INDEX uq_product_primary_identifier
    ON product_identifiers (product_id)
    WHERE is_primary = TRUE;

CREATE INDEX idx_product_identifiers_product
    ON product_identifiers (product_id);
