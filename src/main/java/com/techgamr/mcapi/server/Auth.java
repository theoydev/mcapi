package com.techgamr.mcapi.server;

import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.mojang.logging.LogUtils;
import com.techgamr.mcapi.McApi;
import com.techgamr.mcapi.utils.Utils;
import io.javalin.http.Context;
import io.javalin.http.Header;
import io.javalin.http.UnauthorizedResponse;
import io.javalin.security.RouteRole;
import net.minecraftforge.fml.loading.FMLPaths;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class Auth {
    public enum Role implements RouteRole {
        /**
         * OPEN auth means this route accepts unauthenticated requests. Use with caution.
         * No attributes will be set with a route is accepted using this role.
         */
        OPEN,
        /**
         * Specifies that this route accepts UUID-authenticated requests from a player using an apikey.
         * When a route is successfully authenticated using this role,
         * the {@link Context#attribute(String) attribute} {@link ApiServer#ATTR_UUID_KEY}
         * will be set to the authenticated user's UUID.
         */
        APIKEY,
        /**
         * Specifies that this route accepts UUID-authenticated requests from a player
         * using an apikey <b>sent over HTTP Basic Auth's password field</b>
         * - for endpoints that need to be available in a browser.
         * When a route is successfully authenticated using this role,
         * the {@link Context#attribute(String) attribute} {@link ApiServer#ATTR_UUID_KEY}
         * will be set to the authenticated user's UUID.
         */
        APIKEY_BASIC_AUTH,
    }

    private static final Path API_KEYS_FILE = FMLPaths.CONFIGDIR.get().resolve(McApi.MODID + "/apikeys.json");
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final SecureRandom random = new SecureRandom();

    /**
     * The beforeMatched handler in requests for authentication.
     */
    public static void authBeforeMatched(@NotNull Context ctx) {
        var roles = ctx.routeRoles();
        if (roles.contains(Role.APIKEY)) {
            var apikey = decodeApiKey(ctx);
            if (apikey != null) {
                var uuid = validateApiKey(ctx, apikey);
                // Successfully authenticated with UUID, set attribute and return
                ctx.attribute(ApiServer.ATTR_UUID_KEY, uuid);
                return;
            }
        }
        if (roles.contains(Role.APIKEY_BASIC_AUTH)) {
            var apikey = decodeBasicAuth(ctx);
            if (apikey != null) {
                var uuid = validateApiKey(ctx, apikey);
                // Successfully authenticated with UUID, set attribute and return
                ctx.attribute(ApiServer.ATTR_UUID_KEY, uuid);
                return;
            }
        }
        if (roles.contains(Role.OPEN)) {
            // Open authentication, return with no attribute
            return;
        }

        // ** Auth failed **
        throw authChallenge(ctx);
    }

    private static @Nullable String decodeApiKey(@NotNull Context ctx) {
        var authHeader = ctx.header(Header.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            authHeader = authHeader.substring(7); // Remove "Bearer " prefix
            return authHeader;
        } else {
            return null; // Not bearer token auth
        }
    }

    private static @Nullable String decodeBasicAuth(@NotNull Context ctx) {
        String header = ctx.header("Authorization");

        if (header == null || !header.startsWith("Basic ")) {
            return null; // Not basic auth
        }

        String decoded;
        try {
            decoded = new String(
                    Base64.getDecoder().decode(header.substring("Basic ".length()).trim()),
                    StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw authChallenge(ctx);
        }

        int separator = decoded.indexOf(':');
        if (separator < 0) {
            throw authChallenge(ctx);
        }

        // ignore username, return password
        return decoded.substring(separator + 1);
    }

    @Contract("_ -> new")
    private static @NotNull UnauthorizedResponse authChallenge(@NotNull Context ctx) {
        if (ctx.routeRoles().contains(Role.APIKEY_BASIC_AUTH)) {
            // Challenge basic auth if this endpoint supports it
            ctx.header("WWW-Authenticate", "Basic realm=\"restricted\"");
        }
        return new UnauthorizedResponse();
    }

    /**
     * Validate an API key against the local database.
     * @param apiKey The API key to validate
     * @return The authenticated UUID.
     */
    private static @NotNull UUID validateApiKey(Context ctx, String apiKey) {
        var keys = apiKeys();
        String hashedApiKey;
        try {
            hashedApiKey = Utils.btoa(MessageDigest.getInstance("SHA-256")
                    .digest(Utils.atob(apiKey)));
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        } catch (IllegalArgumentException e) {
            // Base64 error
            throw authChallenge(ctx);
        }
        var uuid = keys.get(hashedApiKey);
        if (uuid == null) {
            throw authChallenge(ctx);
        } else {
            return uuid;
        }
    }

    private static final Object KEYS_LOCK = new Object();
    private static volatile Map<String, UUID> playerApiKeys = null;

    /**
     * Get the API key map.
     * @return the map of hashed apikey to player UUID
     */
    private static @NotNull Map<String, UUID> apiKeys() {
        Map<String, UUID> keys = playerApiKeys;
        if (keys == null) {
            synchronized (KEYS_LOCK) {
                try {
                    if (Files.exists(API_KEYS_FILE)) {
                        Map<String, String> raw = Utils.GSON.fromJson(
                                Files.readString(API_KEYS_FILE),
                                new TypeToken<Map<String, String>>() {
                                }.getType());
                        if (raw == null) {
                            throw new IOException("API keys file is empty or invalid");
                        }
                        Map<String, UUID> uuidMap = new ConcurrentHashMap<>();
                        for (var entry : raw.entrySet()) {
                            try {
                                UUID uuid = UUID.fromString(entry.getValue());
                                if (!uuid.equals(Utils.NULL_UUID)) {
                                    uuidMap.put(entry.getKey(), uuid);
                                }
                            } catch (IllegalArgumentException e) {
                                LOGGER.error("Skipping malformed API key entry for hash {}", entry.getKey());
                            }
                        }
                        playerApiKeys = uuidMap;
                    } else {
                        playerApiKeys = new ConcurrentHashMap<>();
                    }
                } catch (IOException | JsonParseException e) {
                    LOGGER.error("Failed to load API keys; refusing to continue without them", e);
                    throw new IllegalStateException("API key store unavailable", e);
                }
                keys = playerApiKeys;
            }
        }
        return keys;
    }

    /**
     * Generate a new apikey for the given player, invalidating the old one.
     * @param playerUuid The UUID to regenerate the API key for.
     * @return The new apikey.
     */
    public static String generateApiKey(UUID playerUuid) {
        LOGGER.info("Regenerating apikey for {}", playerUuid);

        byte[] apiKey = new byte[32];
        random.nextBytes(apiKey);
        byte[] apiKeyHash;
        try {
            apiKeyHash = MessageDigest.getInstance("SHA-256").digest(apiKey);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }

        String hashString = Utils.btoa(apiKeyHash);

        synchronized (KEYS_LOCK) {
            Map<String, UUID> updated = new ConcurrentHashMap<>(apiKeys());
            updated.values().removeIf(value -> value.equals(playerUuid));
            updated.put(hashString, playerUuid);

            // If this throws, the in-memory map is untouched and the old key remains valid.
            Path dir = API_KEYS_FILE.getParent();
            Path tmp = null;
            try {
                Files.createDirectories(dir);
                tmp = Files.createTempFile(dir, API_KEYS_FILE.getFileName().toString(), ".tmp");
                byte[] bytes = Utils.GSON.toJson(updated).getBytes(StandardCharsets.UTF_8);
                try (FileOutputStream out = new FileOutputStream(tmp.toFile())) {
                    out.write(bytes);
                    out.getFD().sync();
                }
                try {
                    Files.move(tmp, API_KEYS_FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, API_KEYS_FILE, StandardCopyOption.REPLACE_EXISTING);
                }
                tmp = null;
            } catch (IOException e) {
                LOGGER.error("Failed to save API keys", e);
                throw new UncheckedIOException("Failed to save API keys", e);
            } finally {
                if (tmp != null) {
                    try {
                        Files.deleteIfExists(tmp);
                    } catch (IOException ignored) {
                        // Best-effort cleanup of a stray temp file
                    }
                }
            }

            playerApiKeys = updated;
        }
        return Utils.btoa(apiKey);
    }
}
