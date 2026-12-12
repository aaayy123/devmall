package dev.devmall.db;

import org.flywaydb.core.Flyway;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Stage 2 runner. Spring services will use the same locations under their own credentials. */
public final class MigrationRunner {
    private static final Set<String> ITERATION_AUDITS = Set.of(
        "catalog_draft_command", "stock_initialization", "catalog_publication", "catalog_edit", "catalog_taxonomy_audit",
        "stock_restock", "stock_adjustment", "order_shipment", "order_after_sale_event", "order_after_sale_completion",
        "order_after_sale_notice_read", "order_review", "order_review_decision", "ai_guide_revision");
    private static String env(String key, String fallback) {
        return System.getenv().getOrDefault(key, fallback);
    }

    private static String required(String key) {
        var value = env(key, "");
        if (value.isBlank()) throw new IllegalArgumentException("Missing environment variable: " + key);
        return value;
    }

    private static String checked(String value, String pattern, String name) {
        if (!value.matches(pattern)) throw new IllegalArgumentException("Invalid " + name);
        return value;
    }

    private static String password(String domain, String role) {
        return required("DEVMALL_" + domain.toUpperCase(java.util.Locale.ROOT) + "_" + role + "_PASSWORD");
    }

    private static String ident(String name) {
        return Character.toString(96)
                + checked(name, "[a-z][a-z0-9_]{0,63}", "SQL identifier") + Character.toString(96);
    }

    private static String principal(String user, String host) {
        return "'" + checked(user, "[a-z][a-z0-9_]{0,31}", "MySQL user") + "'@'" + host + "'";
    }

    private static String jdbc(String host, int port, String database, String ssl, boolean create) {
        return "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?sslMode=" + ssl + "&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true"
                + "&characterEncoding=UTF-8&connectTimeout=5000&socketTimeout=120000"
                + (ssl.equals("DISABLED") ? "&allowPublicKeyRetrieval=true" : "")
                + (create ? "&createDatabaseIfNotExist=true" : "");
    }

    private static void bootstrap(Connection admin, String domain, String db, String accountHost) throws SQLException {
        try (var stmt = admin.createStatement()) {
            // MySQL errors on explicit CREATE DATABASE containing "_" when the connection
            // lacks DB-level CREATE; only admin and per-database migrator may create it.
            stmt.execute("CREATE DATABASE IF NOT EXISTS " + ident(db)
                    + " DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        }
        var migrator = principal(db + "_migrator", accountHost);
        var app = principal(db + "_app", accountHost);
        createAccount(admin, migrator, password(domain, "MIGRATOR"));
        createAccount(admin, app, password(domain, "APP"));
        try (var stmt = admin.createStatement()) {
            // MySQL interprets '_' in DB-level grant patterns as a wildcard. Escape it.
            String dbPattern = Character.toString(96) + db.replace("_", "\\_") + Character.toString(96);
            stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP, REFERENCES ON "
                    + dbPattern + ".* TO " + migrator);
        }
    }

    private static void createAccount(Connection admin, String principal, String secret) throws SQLException {
        try (var stmt = admin.prepareStatement("CREATE USER IF NOT EXISTS " + principal + " IDENTIFIED BY ?")) {
            stmt.setString(1, secret);
            stmt.execute();
        }
    }

    private static void grantApp(Connection admin, String db, String accountHost) throws SQLException {
        var principal = principal(db + "_app", accountHost);
        var names = new ArrayList<String>();
        try (var stmt = admin.prepareStatement(
                "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA=? AND TABLE_TYPE='BASE TABLE'")) {
            stmt.setString(1, db);
            try (var rows = stmt.executeQuery()) {
                while (rows.next()) names.add(rows.getString(1));
            }
        }
        if (!names.contains("flyway_schema_history")) throw new IllegalStateException("Migrate before grants: " + db);
        try (var stmt = admin.createStatement()) {
            for (String table : names) {
                if (Set.of("flyway_schema_history", "undo_log").contains(table)) continue;
                // Restrict append-only security audit tables at the DB privilege level.
                var scopedTable = ident(db) + "." + ident(table);
                if (ITERATION_AUDITS.contains(table)) {
                    // Bring pre-release environments that already granted all DML to this table into alignment.
                    stmt.execute("REVOKE IF EXISTS UPDATE, DELETE ON " + scopedTable + " FROM " + principal);
                }
                var rights = (ITERATION_AUDITS.contains(table) || Set.of("admin_audit_log", "user_login_log").contains(table))
                        ? "SELECT, INSERT" : "SELECT, INSERT, UPDATE, DELETE";
                stmt.execute("GRANT " + rights + " ON " + scopedTable + " TO " + principal);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        var action = checked(env("DEVMALL_DB_ACTION", "migrate"),
                "all|bootstrap|migrate|grant|validate", "action");
        var mode = checked(env("DEVMALL_DB_MODE", "dev"), "dev|prod", "mode");
        var host = checked(env("DEVMALL_DB_HOST", "127.0.0.1"), "[A-Za-z0-9.\\-]+", "host");
        int port = Integer.parseInt(env("DEVMALL_DB_PORT", "3306"));
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid port");
        var ssl = checked(env("DEVMALL_DB_SSL_MODE", mode.equals("prod") ? "VERIFY_IDENTITY" : "DISABLED"),
                "DISABLED|VERIFY_IDENTITY", "TLS mode");
        if (mode.equals("prod") && ssl.equals("DISABLED") && !Set.of("localhost", "127.0.0.1").contains(host)) {
            throw new IllegalArgumentException("Production over the network requires TLS identity verification");
        }
        var pattern = "[a-z][a-z0-9]{1,7}";
        var prefix = checked(env("DEVMALL_DB_PREFIX", "devmall"), pattern, "database prefix");
        var accountHost = checked(env("DEVMALL_DB_ACCOUNT_HOST", "localhost"), "[a-zA-Z0-9.:%_\\-]+", "account host");
        var workspace = Path.of(env("DEVMALL_REPO_ROOT", ".")).toAbsolutePath().normalize();
        List<String> domains = Files.readAllLines(workspace.resolve("deploy/db/domains.txt"))
                .stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        var only = env("DEVMALL_DB_DOMAIN", "");
        if (!only.isEmpty() && !domains.contains(only)) throw new IllegalArgumentException("Unknown domain");

        var adminRequired = Set.of("all", "bootstrap", "grant").contains(action);
        try (var admin = adminRequired ? DriverManager.getConnection(jdbc(host, port, "", ssl, false),
                env("DEVMALL_DB_ADMIN_USER", "root"), required("MYSQL_ROOT_PASSWORD")) : null) {
            for (var d : domains) {
                if (!only.isEmpty() && !only.equals(d)) continue;
                checked(d, "[a-z]+", "domain");
                var db = prefix + "_" + d;
                if (Set.of("all", "bootstrap").contains(action)) bootstrap(admin, d, db, accountHost);
                if (Set.of("all", "migrate", "validate").contains(action)) {
                    var p = workspace.resolve("server/devmall-" + d + "-service/src/main/resources/db");
                    List<String> locations = new ArrayList<>();
                    locations.add("filesystem:" + p.resolve("migration").toString().replace('\\', '/'));
                    if (mode.equals("dev")) locations.add("filesystem:" + p.resolve("seed/dev").toString().replace('\\', '/'));
                    var flyway = Flyway.configure().dataSource(jdbc(host, port, db, ssl, !action.equals("validate")),
                            db + "_migrator", password(d, "MIGRATOR"))
                            .defaultSchema(db).locations(locations.toArray(String[]::new)).encoding("UTF-8")
                            .validateMigrationNaming(true).cleanDisabled(true).load();
                    if (action.equals("validate")) {
                        flyway.validate();
                        System.out.printf("VALIDATE %s %s OK%n", mode, d);
                    } else {
                        var result = flyway.migrate();
                        System.out.printf("MIGRATE %s %s applied=%d%n", mode, d, result.migrationsExecuted);
                    }
                }
                if (Set.of("all", "grant").contains(action)) grantApp(admin, db, accountHost);
            }
        }
    }
}
