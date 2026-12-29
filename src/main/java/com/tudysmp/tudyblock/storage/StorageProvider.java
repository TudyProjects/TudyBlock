package com.tudysmp.tudyblock.storage;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface StorageProvider {

    CompletableFuture<Void> init();

    CompletableFuture<Map<UUID, Map<UUID, String>>> loadAll();

    CompletableFuture<Void> addBlock(UUID blockerId, UUID blockedId, String blockedName, long createdAt);

    CompletableFuture<Void> removeBlock(UUID blockerId, UUID blockedId);

    void shutdown();
}
