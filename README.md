# mcapi

A simple mod which provides an HTTP API for users and server owners to interact with Minecraft servers.

**WARNING** This is a work in progress, NOT PRODUCTION READY and not safe to expose to the Internet yet.

## Usage

Use `/mcapi key` in-game to get an apikey. Must be passed as a bearer token with all requests.

The mod provides several APIs to interact with the server. Visit the server in the browser to view the openapi documentation.

## Deployment

Add the mod jar to your server's mods folder. There is no need to install on the client.

This will start a server on 127.0.0.1:3333.
HTTPS is not currently supported, so make sure to use a reverse proxy instead of opening the port directly.
