package com.techgamr.mcapi.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.mojang.logging.LogUtils;
import com.techgamr.mcapi.McApi;
import com.techgamr.mcapi.server.controllers.ChatController;
import com.techgamr.mcapi.server.controllers.CreateController;
import com.techgamr.mcapi.server.controllers.InfoController;
import io.javalin.Javalin;
import io.javalin.config.Key;
import io.javalin.json.JavalinJackson;
import io.javalin.openapi.plugin.OpenApiPlugin;
import io.javalin.openapi.plugin.redoc.ReDocPlugin;
import io.javalin.openapi.plugin.swagger.SwaggerPlugin;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

import java.util.Map;
import java.util.Objects;

import static io.javalin.apibuilder.ApiBuilder.*;

public class ApiServer {
    private Javalin app;
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final Key<MinecraftServer> CTX_APPDATA_SERVER_KEY = new Key<>("mcserver");
    public static final Key<ServerConfig> CTX_APPDATA_CONFIG_KEY = new Key<>("config");
    public static final String ATTR_UUID_KEY = "playerUUID";

    public void start(MinecraftServer server) {
        ServerConfig serverCfg = ServerConfig.readFromFile();
        app = Javalin.create(config -> {
            // JSON config & plugins
            config.jsonMapper(new JavalinJackson(
                    new ObjectMapper().registerModule(new Jdk8Module()), true
            ));
            var url = Thread.currentThread().getContextClassLoader()
                    .getResource("openapi-plugin/openapi-default.json");
            LOGGER.info("openapi spec resource: {}", url);
            config.registerPlugin(new OpenApiPlugin(pluginConfig ->
                    pluginConfig
                            .withDocumentationPath("/openapi")
                            .withPrettyOutput()
                            .withDefinitionConfiguration((version, definition) ->
                                    definition.info(info -> info.title(McApi.MODID))
                            )
            ));
            config.registerPlugin(new SwaggerPlugin());
            config.registerPlugin(new ReDocPlugin());
            config.bundledPlugins.enableCors(cors -> cors.addRule(it -> {
//                        it.reflectClientOrigin = true;
                it.maxAge = 3600;
                it.anyHost();
            }));
            // App data
            config.appData(CTX_APPDATA_SERVER_KEY, server);
            config.appData(CTX_APPDATA_CONFIG_KEY, serverCfg);
            // Add auth access handler
            config.routes.beforeMatched(Auth::handleAccess);
            // Routes
            config.routes.apiBuilder(() -> {
                get("/", ctx -> ctx.json(Map.of("uuid", Objects.requireNonNull(ctx.attribute(ATTR_UUID_KEY)))));
                path("info", () -> {
                    get(InfoController::info);
                    get("/server-icon", InfoController::serverIcon);
                    get("/mod-logo/{modid}", InfoController::modLogo);
                });
                get("/tp", InfoController::tp);
                path("chat", () -> {
                    get(ChatController::getChat);
                    post(ChatController::sendBroadcast);
                    path("{player}", () -> post(ChatController::sendMessage));
                });
                path("create", () -> {
                    path("stations", () -> get(CreateController::getAllStations));
                    path("train", () -> {
                        get(CreateController::getTrains);
                        post(CreateController::setTrain);
                        path("{id}", () -> {
                            get(CreateController::getTrain);
                            post(CreateController::setTrain);
                        });
                        path("by-name/{name}", () -> get(CreateController::getTrainByName));
                    });
                });
            });
        }).start(serverCfg.host, serverCfg.port);
    }

    public void restart(MinecraftServer server) {
        LOGGER.info("Restarting Javalin server");
        stop();
        start(server);
    }

    public void stop() {
        if (app != null) {
            app.stop();
        }
    }
}
