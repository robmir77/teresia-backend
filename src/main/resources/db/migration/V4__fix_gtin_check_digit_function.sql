-- Fix the GTIN regular expression without changing the already-applied V3 checksum.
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
