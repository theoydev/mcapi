package com.techgamr.mcapi.server;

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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.*;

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
        UUID,
        /**
         * Specifies that this route accepts UUID-authenticated requests from a player
         * using an apikey <b>sent over HTTP Basic Auth's password field</b>
         * - for endpoints that need to be available in a browser.
         * When a route is successfully authenticated using this role,
         * the {@link Context#attribute(String) attribute} {@link ApiServer#ATTR_UUID_KEY}
         * will be set to the authenticated user's UUID.
         */
        BasicAuth,
    }

    private static final Path API_KEYS_FILE = FMLPaths.CONFIGDIR.get().resolve(McApi.MODID + "/apikeys.json");
    private static Map<String, String> playerApiKeys = null;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final SecureRandom random = new SecureRandom();

    /**
     * The beforeMatched handler in requests for authentication.
     */
    public static void authBeforeMatched(@NotNull Context ctx) {
        var roles = ctx.routeRoles();
        if (roles.contains(Role.UUID)) {
            var apikey = decodeApiKey(ctx);
            if (apikey != null) {
                var uuid = validateApiKey(ctx, apikey);
                // Successfully authenticated with UUID, set attribute and return
                ctx.attribute(ApiServer.ATTR_UUID_KEY, uuid);
                return;
            }
        }
        if (roles.contains(Role.BasicAuth)) {
            var apikey = decodeBasicAuth(ctx);
            LOGGER.info("Basic auth apikey: {}", apikey);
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
        if (ctx.routeRoles().contains(Role.BasicAuth)) {
            // Challenge basic auth if this endpoint supports it
            ctx.header("WWW-Authenticate", "Basic realm=\"restricted\"");
        }
        return new UnauthorizedResponse();
    }

    /**
     * Validate an API key against the local database.
     * @param apiKey The API key to validate
     * @return The authenticated UUID, or {@code null} if this API key was invalid.
     */
    public static @NotNull UUID validateApiKey(Context ctx, String apiKey) {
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
        if (playerApiKeys == null) {
            loadApiKeysFromFile();
        }
        var uuid = Optional.ofNullable(playerApiKeys.get(hashedApiKey)).map(UUID::fromString);
        if (uuid.isEmpty()) {
            throw authChallenge(ctx);
        }
        if (uuid.get().equals(Utils.NULL_UUID)) {
            LOGGER.error("null UUID found in auth file");
            throw authChallenge(ctx);
        } else {
            return uuid.get();
        }
    }

    public static String generateApiKey(UUID playerUuid) {
        LOGGER.info("Regenerating apikey for {}", playerUuid);
        if (playerApiKeys == null) {
            loadApiKeysFromFile();
        }
        // generate apikey
        byte[] apiKey = new byte[32];
        random.nextBytes(apiKey);
        // generate and save hash
        byte[] apiKeyHash;
        try {
            apiKeyHash = MessageDigest.getInstance("SHA-256").digest(apiKey);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
        // remove existing keys from the DB
        playerApiKeys.values().removeIf(value -> value.equals(playerUuid.toString()));
        // add the new key to the DB
        playerApiKeys.put(Utils.btoa(apiKeyHash), playerUuid.toString());
        // save the DB
        saveApiKeysToFile();
        // return base64 apikey to player
        return Utils.btoa(apiKey);
    }

    private static void saveApiKeysToFile() {
        try {
            Files.createDirectories(API_KEYS_FILE.getParent());
            Files.writeString(API_KEYS_FILE, Utils.GSON.toJson(playerApiKeys));
        } catch (IOException e) {
            LOGGER.error("Failed to save API keys", e);
        }
    }

    private static void loadApiKeysFromFile() {
        try {
            if (Files.exists(API_KEYS_FILE)) {
                playerApiKeys = Utils.GSON.fromJson(Files.readString(API_KEYS_FILE), new TypeToken<Map<String, String>>() {
                }.getType());
                if (playerApiKeys == null) {
                    throw new IOException("playerApiKeys == null");
                }
            } else {
                throw new IOException("Api keys file does not exist");
            }
        } catch (IOException e) {
            LOGGER.error("Failed to load API keys", e);
        } finally {
            if (playerApiKeys == null) {
                playerApiKeys = new HashMap<>();
            }
        }
    }
}
