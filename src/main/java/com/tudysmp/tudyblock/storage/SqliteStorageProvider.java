package com.tudysmp.tudyblock.storage;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class SqliteStorageProvider implements StorageProvider {

    private final SqliteDatabase database;

    public SqliteStorageProvider(SqliteDatabase database) {
        this.database = database;
    }

    @Override
    public CompletableFuture<Void> init() {
        return database.run(conn -> {
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS tudyblock_blocks (
                            blocker_uuid TEXT NOT NULL,
                            blocked_uuid TEXT NOT NULL,
                            blocked_name TEXT NOT NULL,
                            created_at   INTEGER NOT NULL,
                            PRIMARY KEY (blocker_uuid, blocked_uuid)
                        )""");
                st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_tudyblock_blocker ON tudyblock_blocks(blocker_uuid)");
            }
        });
    }

    @Override
    public CompletableFuture<Map<UUID, Map<UUID, String>>> loadAll() {
        return database.supply(conn -> {
            Map<UUID, Map<UUID, String>> result = new HashMap<>();
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT blocker_uuid, blocked_uuid, blocked_name FROM tudyblock_blocks")) {
                while (rs.next()) {
                    try {
                        UUID blocker = UUID.fromString(rs.getString("blocker_uuid"));
                        UUID blocked = UUID.fromString(rs.getString("blocked_uuid"));
                        String name = rs.getString("blocked_name");
                        result.computeIfAbsent(blocker, k -> new ConcurrentHashMap<>()).put(blocked, name);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            return result;
        });
    }

    @Override
    public CompletableFuture<Void> addBlock(UUID blockerId, UUID blockedId, String blockedName, long createdAt) {
        return database.run(conn -> {
            String sql = """
                    INSERT INTO tudyblock_blocks (blocker_uuid, blocked_uuid, blocked_name, created_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(blocker_uuid, blocked_uuid) DO UPDATE SET blocked_name = excluded.blocked_name""";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, blockerId.toString());
                ps.setString(2, blockedId.toString());
                ps.setString(3, blockedName);
                ps.setLong(4, createdAt);
                ps.executeUpdate();
            }
        });
    }

    @Override
    public CompletableFuture<Void> removeBlock(UUID blockerId, UUID blockedId) {
        return database.run(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM tudyblock_blocks WHERE blocker_uuid = ? AND blocked_uuid = ?")) {
                ps.setString(1, blockerId.toString());
                ps.setString(2, blockedId.toString());
                ps.executeUpdate();
            }
        });
    }

    @Override
    public void shutdown() {
        database.close();
    }
}
