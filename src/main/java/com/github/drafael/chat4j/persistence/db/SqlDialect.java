package com.github.drafael.chat4j.persistence.db;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

public interface SqlDialect {

    StorageBackend backend();

    String migrationLocation();

    void bindUuid(PreparedStatement statement, int parameterIndex, UUID value) throws SQLException;

    UUID readUuid(ResultSet resultSet, String columnLabel) throws SQLException;

    // Map a zero-based boundary in LOWER(text) back to the original text.
    default String originalOffsetExpression(String text, String offset, boolean end) {
        return offset;
    }
}
