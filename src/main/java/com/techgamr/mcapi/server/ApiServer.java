package com.techgamr.mcapi.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.mojang.logging.LogUtils;
import com.techgamr.mcapi.server.controllers.CreateController;
import com.techgamr.mcapi.server.controllers.GeneralController;
import io.javalin.Javalin;
import io.javalin.config.Key;
import io.javalin.http.Context;
import io.javalin.http.Header;
import io.javalin.http.UnauthorizedResponse;
import io.javalin.json.JavalinJackson;
import io.javalin.openapi.OpenApi;
import io.javalin.openapi.OpenApiContent;
import io.javalin.openapi.OpenApiResponse;
import io.javalin.openapi.OpenApiSecurity;
import io.javalin.openapi.plugin.OpenApiPlugin;
import io.javalin.openapi.plugin.redoc.ReDocPlugin;
import io.javalin.openapi.plugin.swagger.SwaggerPlugin;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.forgespi.language.IModInfo;
import org.slf4j.Logger;

import java.util.UUID;

import static io.javalin.apibuilder.ApiBuilder.*;

public class ApiServer {
    private Javalin app;
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final Key<MinecraftServer> CTX_APPDATA_SERVER_KEY = new Key<>("mcserver");
    public static final Key<ServerConfig> CTX_APPDATA_CONFIG_KEY = new Key<>("config");
    public static final String ATTR_UUID_KEY = "playerUUID";

    public final IModInfo modInfo;

    public ApiServer(ModContainer modContainer) {
        modInfo = modContainer.getModInfo();
    }

    /**
     * Loader for resources used in the api server
     */
//    private static final ClassLoader loader = Thread.currentThread().getContextClassLoader();
    private static final ClassLoader loader = ApiServer.class.getClassLoader();

    public void start(MinecraftServer server) {
        ServerConfig serverCfg = ServerConfig.readFromFile();
        app = Javalin.create(config -> {
            // JSON config & plugins
            config.jsonMapper(new JavalinJackson(
                    new ObjectMapper().registerModule(new Jdk8Module()), true
            ));
            config.registerPlugin(new OpenApiPlugin(
                    pluginConfig -> pluginConfig
                            .withRoles(Auth.Role.APIKEY, Auth.Role.APIKEY_BASIC_AUTH)
                            .withResourceClassLoader(loader)
                            .withDefinitionConfiguration((version, definition) -> definition
                                    .withBearerAuth()
                            )
            ));
            config.registerPlugin(new SwaggerPlugin(
                    pluginConfig -> pluginConfig
                            .withRoles(Auth.Role.APIKEY_BASIC_AUTH)
                            .withResourceClassLoader(loader)
            ));
            config.registerPlugin(new ReDocPlugin(
                    pluginConfig -> pluginConfig
                            .withRoles(Auth.Role.APIKEY_BASIC_AUTH)
                            .withResourceClassLoader(loader)
            ));
            config.bundledPlugins.enableCors(cors -> cors.addRule(it -> {
//                        it.reflectClientOrigin = true;
                it.maxAge = 3600;
                it.anyHost();
            }));
            // App data
            config.appData(CTX_APPDATA_SERVER_KEY, server);
            config.appData(CTX_APPDATA_CONFIG_KEY, serverCfg);
            // Add auth access handler
            config.routes.beforeMatched(Auth::authBeforeMatched);
            // 401 for 404s
            config.routes.error(404, ctx -> {
                throw new UnauthorizedResponse();
            });
            // Routes
            config.routes.apiBuilder(() -> {
                get("/", this::rootRoute, Auth.Role.APIKEY, Auth.Role.APIKEY_BASIC_AUTH);
                path("general", () -> {
                    get("status", GeneralController::status, Auth.Role.APIKEY);
                    get("mods", GeneralController::mods, Auth.Role.APIKEY);
                    get("serverIcon", GeneralController::serverIcon, Auth.Role.APIKEY);
                    get("modIcon/{modid}", GeneralController::modIcon, Auth.Role.APIKEY);
                    get("location", GeneralController::getLocation, Auth.Role.APIKEY);
                    post("location", GeneralController::postLocation, Auth.Role.APIKEY);
                    post("kick", GeneralController::kick, Auth.Role.APIKEY);
                    path("chat", () -> {
                        get(GeneralController::getChat, Auth.Role.APIKEY);
                        post(GeneralController::sendChatGlobal, Auth.Role.APIKEY);
                        path("{player}", () -> post(GeneralController::sendChatMessage, Auth.Role.APIKEY));
                    });
                });
                path("create", () -> {
                    path("stations", () -> get(CreateController::createListStations, Auth.Role.APIKEY));
                    path("train", () -> {
                        get(CreateController::createGetAllTrains, Auth.Role.APIKEY);
                        path("{id}", () -> {
                            get(CreateController::createGetTrain, Auth.Role.APIKEY);
                            post(CreateController::createSetTrain, Auth.Role.APIKEY);
                        });
                        path("by-name/{name}", () -> get(CreateController::createGetTrainByName, Auth.Role.APIKEY));
                    });
                });
            });
        }).start(serverCfg.host, serverCfg.port);
    }

    public record PingResponse(String version, UUID callingUUID) {
        public PingResponse(IModInfo modInfo, UUID callingUUID) {
            this(modInfo.getVersion().toString(), callingUUID);
        }
    }

    @OpenApi(
            path = "/",
            summary = "Ping the server",
            security = @OpenApiSecurity(name = "BearerAuth"),
            tags = {"General"},
            responses = {
                    @OpenApiResponse(status = "200", content = @OpenApiContent(from = PingResponse.class))
            }
    )
    public void rootRoute(Context ctx) {
        UUID callingUuid = ctx.attribute(ApiServer.ATTR_UUID_KEY);
        assert callingUuid != null;

        String accept = ctx.header(Header.ACCEPT);
        boolean wantsHtml = accept != null && accept.contains("text/html");

        // Tell caches that the response varies by Accept header
        ctx.header(Header.VARY, "Accept");

        if (wantsHtml) {
            ctx.html("""
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                      <meta charset="UTF-8">
                      <title>%s</title>
                    </head>
                    <body>
                      <h1>%s</h1>
                      <p>Version %s</p>
                      <p>Your UUID: <code>%s</code></p>
                      <a href="/openapi?v=default"><code>openapi.json</code></a>
                      <a href="/swagger">Swagger UI</a>
                      <a href="/redoc">Redoc UI</a>
                    </body>
                    </html>
                    """
                    .formatted(
                            modInfo.getDisplayName(),
                            modInfo.getDisplayName(),
                            modInfo.getVersion().toString(),
                            callingUuid
                    )
            );
        } else {
            ctx.json(new PingResponse(modInfo, callingUuid));
        }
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
