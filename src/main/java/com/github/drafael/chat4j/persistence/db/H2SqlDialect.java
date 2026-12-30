package com.github.drafael.chat4j.persistence.db;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

public final class H2SqlDialect implements SqlDialect {

    @Override
    public StorageBackend backend() {
        return StorageBackend.H2;
    }

    @Override
    public String migrationLocation() {
        return "classpath:db/migration/h2";
    }

    @Override
    public void bindUuid(PreparedStatement statement, int parameterIndex, UUID value) throws SQLException {
        statement.setObject(parameterIndex, value);
    }

    @Override
    public UUID readUuid(ResultSet resultSet, String columnLabel) throws SQLException {
        return resultSet.getObject(columnLabel, UUID.class);
    }

    @Override
    public String originalOffsetExpression(String text, String offset, boolean end) {
        // LOWER can expand İ into i + combining dot. Mark the extra unit on the left for
        // starts and on the right for ends so a partial match includes the whole character.
        return """
                CASE WHEN LENGTH(%1$s) = LENGTH(LOWER(%1$s)) THEN %2$s
                     ELSE LENGTH(REPLACE(LEFT(REPLACE(%1$s, 'İ', '%3$s'), %2$s), 'İ', '')) END
                """.formatted(text, offset, end ? "iİ" : "İi");
    }
}
