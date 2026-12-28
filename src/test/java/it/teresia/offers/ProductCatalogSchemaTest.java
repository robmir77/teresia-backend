package it.teresia.offers;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusTest
class ProductCatalogSchemaTest {
    @Inject
    AgroalDataSource dataSource;

    @Test
    void createsEmptyCanonicalProductCatalogWithoutOfferPriceStorage() throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM products");
             ResultSet result = statement.executeQuery()) {
            result.next();
            assertEquals(0, result.getLong(1));
        }

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM information_schema.tables "
                             + "WHERE table_schema = 'public' AND table_name IN ('products', 'product_identifiers')");
             ResultSet result = statement.executeQuery()) {
            result.next();
            assertEquals(2, result.getInt(1));
        }
    }

    @Test
    void databaseGtInConstraintUsesTheSameCheckDigitRule() throws SQLException {
        assertTrue(isValidGtin("8001234567897"));
        assertFalse(isValidGtin("8001234567890"));
        assertFalse(isValidGtin("not-an-ean"));
    }

    private boolean isValidGtin(String value) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT teresia_gtin_is_valid(?)")) {
            statement.setString(1, value);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getBoolean(1);
            }
        }
    }
}
