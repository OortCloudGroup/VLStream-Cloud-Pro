package com.ruoyi.vlstream.pro.iot;

import org.h2.tools.RunScript;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.SQLException;

/** Use the real Flyway table definitions in an isolated H2 database in MySQL mode. */
public final class IotTestSchema {
    private IotTestSchema() {
    }

    public static Path migrations() {
        Path root = Paths.get("ruoyi-admin/src/main/resources/db/migration");
        return Files.isDirectory(root) ? root : Paths.get("..").resolve(root);
    }

    public static void initialize(DataSource ds) throws IOException {
        JdbcTemplate db = new JdbcTemplate(ds);
        createTables(db, "V2_0_0_001__pro_iot_core.sql", "iot_product", "iot_thing_model", "iot_protocol_codec");
        createTables(db, "V2_0_0_006__pro_phase3_protocols_tsdb.sql", "iot_gateway_endpoint");
        execute(ds, "V2_0_0_011__pro_template_metadata_and_snmp.sql");
        execute(ds, "V2_0_0_017__pro_iot_plaza_source_refs.sql");
    }

    public static void execute(DataSource ds, String migration) throws IOException {
        // Stream large seed statements on one connection so session variables survive between inserts.
        try (Connection connection = ds.getConnection();
             Reader reader = Files.newBufferedReader(migrations().resolve(migration), StandardCharsets.UTF_8)) {
            RunScript.execute(connection, reader);
        } catch (SQLException ex) {
            throw new IOException("Failed to apply " + migration, ex);
        }
    }

    static void createTables(JdbcTemplate db, String migration, String... tables) throws IOException {
        String ddl = new String(Files.readAllBytes(migrations().resolve(migration)), StandardCharsets.UTF_8);
        for (String table : tables) {
            int start = ddl.indexOf("CREATE TABLE IF NOT EXISTS " + table + " (");
            db.execute(ddl.substring(start, ddl.indexOf(") ENGINE=", start) + 1));
        }
    }
}
